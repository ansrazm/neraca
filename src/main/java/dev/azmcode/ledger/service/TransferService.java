package dev.azmcode.ledger.service;

import dev.azmcode.ledger.domain.*;
import dev.azmcode.ledger.repository.AccountRepository;
import dev.azmcode.ledger.repository.LedgerRepository;
import dev.azmcode.ledger.repository.TransferRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Moves money between two accounts atomically.
 *
 * Guarantees:
 *  - Idempotent: replaying the same key + payload returns the original transfer, money moves once.
 *    Same key with a different payload is rejected.
 *  - No deadlock: both account locks are always taken in ascending account-id order.
 *  - All-or-nothing: funds are checked before any balance changes; failed transfers leave no trace.
 *  - Double-entry: each transfer appends exactly one DEBIT and one CREDIT entry of equal amount.
 *
 * Known limitation (by design for the in-memory phase): per-key locks are never evicted.
 * The persistent version replaces this with a UNIQUE constraint on the idempotency key.
 */
public class TransferService {

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final LedgerRepository ledger;
    private final Clock clock;
    private final Map<String, Object> keyLocks = new ConcurrentHashMap<>();

    public TransferService(AccountRepository accounts, TransferRepository transfers,
                           LedgerRepository ledger, Clock clock) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.ledger = ledger;
        this.clock = clock;
    }

    public Transfer transfer(TransferCommand cmd) {
        Object keyLock = keyLocks.computeIfAbsent(cmd.idempotencyKey(), k -> new Object());
        synchronized (keyLock) {
            Optional<Transfer> existing = transfers.findByIdempotencyKey(cmd.idempotencyKey());
            if (existing.isPresent()) {
                if (existing.get().matches(cmd)) {
                    return existing.get();
                }
                throw new IdempotencyConflictException(cmd.idempotencyKey());
            }
            return execute(cmd);
        }
    }

    private Transfer execute(TransferCommand cmd) {
        Account from = accounts.findById(cmd.fromAccountId())
                .orElseThrow(() -> new AccountNotFoundException(cmd.fromAccountId()));
        Account to = accounts.findById(cmd.toAccountId())
                .orElseThrow(() -> new AccountNotFoundException(cmd.toAccountId()));

        if (!from.currency().equals(cmd.amount().currency()) || !to.currency().equals(cmd.amount().currency())) {
            throw new InvalidTransferException("currency mismatch between accounts and amount");
        }

        Account first = from.id().compareTo(to.id()) < 0 ? from : to;
        Account second = first == from ? to : from;

        first.lock();
        try {
            second.lock();
            try {
                Money fromAfter = from.debit(cmd.amount()); // throws before any mutation if funds are short
                Money toAfter = to.credit(cmd.amount());

                Instant now = clock.instant();
                String transferId = UUID.randomUUID().toString();
                ledger.append(new LedgerEntry(UUID.randomUUID().toString(), transferId, from.id(),
                        EntryType.DEBIT, cmd.amount(), fromAfter, now));
                ledger.append(new LedgerEntry(UUID.randomUUID().toString(), transferId, to.id(),
                        EntryType.CREDIT, cmd.amount(), toAfter, now));

                Transfer transfer = new Transfer(transferId, cmd.idempotencyKey(),
                        from.id(), to.id(), cmd.amount(), now);
                transfers.save(transfer);
                return transfer;
            } finally {
                second.unlock();
            }
        } finally {
            first.unlock();
        }
    }
}
