package dev.azmcode.ledger.service;

import dev.azmcode.ledger.domain.*;
import dev.azmcode.ledger.repository.AccountRepository;
import dev.azmcode.ledger.repository.LedgerRepository;
import dev.azmcode.ledger.repository.TransferRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Moves money between two accounts atomically.
 *
 * Guarantees:
 *  - Idempotent: replaying the same key + payload returns the original transfer, money moves once.
 *    Same key with a different payload is rejected. Across requests and instances the database's
 *    UNIQUE(idempotency_key) decides the winner (see {@link TransferRepository#insertIfAbsent}).
 *  - No deadlock: both accounts are always locked in ascending account-id order
 *    (row locks via findByIdForUpdate on PostgreSQL, per-account locks in memory).
 *  - All-or-nothing: the whole transfer runs inside {@link Atomic}; funds are checked before anything
 *    is written, so a failed transfer leaves no trace.
 *  - Double-entry: each transfer appends exactly one DEBIT and one CREDIT entry of equal amount.
 *
 * The JVM lock below is striped (a fixed number of monitors chosen by key hash), so memory stays bounded
 * however many distinct keys arrive. It only saves work inside one process; correctness across processes
 * comes from the database constraint, not from it.
 */
public class TransferService {

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final LedgerRepository ledger;
    private final Clock clock;
    private final Atomic atomic;
    private static final int LOCK_STRIPES = 256;

    private final Object[] keyLocks = newStripes();

    public TransferService(AccountRepository accounts, TransferRepository transfers,
                           LedgerRepository ledger, Clock clock) {
        this(accounts, transfers, ledger, clock, Atomic.NONE);
    }

    public TransferService(AccountRepository accounts, TransferRepository transfers,
                           LedgerRepository ledger, Clock clock, Atomic atomic) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.ledger = ledger;
        this.clock = clock;
        this.atomic = atomic;
    }

    public Transfer transfer(TransferCommand cmd) {
        Object keyLock = keyLocks[Math.floorMod(cmd.idempotencyKey().hashCode(), LOCK_STRIPES)];
        // The JVM lock is taken outside the transaction so a same-key retry in this process only starts
        // after the first one has committed.
        synchronized (keyLock) {
            return atomic.execute(() -> {
                Optional<Transfer> existing = transfers.findByIdempotencyKey(cmd.idempotencyKey());
                if (existing.isPresent()) {
                    return replay(existing.get(), cmd);
                }
                return execute(cmd);
            });
        }
    }

    private static Object[] newStripes() {
        Object[] stripes = new Object[LOCK_STRIPES];
        for (int i = 0; i < stripes.length; i++) {
            stripes[i] = new Object();
        }
        return stripes;
    }

    private Transfer replay(Transfer existing, TransferCommand cmd) {
        if (existing.matches(cmd)) {
            return existing;
        }
        throw new IdempotencyConflictException(cmd.idempotencyKey());
    }

    private Transfer execute(TransferCommand cmd) {
        // Lock in ascending id order no matter which side is the sender.
        boolean fromFirst = cmd.fromAccountId().compareTo(cmd.toAccountId()) < 0;
        String firstId = fromFirst ? cmd.fromAccountId() : cmd.toAccountId();
        String secondId = fromFirst ? cmd.toAccountId() : cmd.fromAccountId();

        Account first = accounts.findByIdForUpdate(firstId)
                .orElseThrow(() -> new AccountNotFoundException(firstId));
        Account second = accounts.findByIdForUpdate(secondId)
                .orElseThrow(() -> new AccountNotFoundException(secondId));
        Account from = fromFirst ? first : second;
        Account to = fromFirst ? second : first;

        // Another instance may have committed this key while we waited for the row locks. Under READ COMMITTED
        // a fresh query now sees it, and the balances we just read already include its effect, so running our
        // copy would wrongly fail (e.g. insufficient funds) instead of replaying the original transfer.
        Optional<Transfer> committedMeanwhile = transfers.findByIdempotencyKey(cmd.idempotencyKey());
        if (committedMeanwhile.isPresent()) {
            return replay(committedMeanwhile.get(), cmd);
        }

        if (!from.currency().equals(cmd.amount().currency()) || !to.currency().equals(cmd.amount().currency())) {
            throw new InvalidTransferException("currency mismatch between accounts and amount");
        }

        first.lock();
        try {
            second.lock();
            try {
                Money fromAfter = from.debit(cmd.amount()); // throws before any write if funds are short
                Money toAfter = to.credit(cmd.amount());

                Instant now = clock.instant();
                String transferId = UUID.randomUUID().toString();
                Transfer transfer = new Transfer(transferId, cmd.idempotencyKey(),
                        from.id(), to.id(), cmd.amount(), now);

                // The transfer row goes first: ledger entries reference it, and the unique key decides
                // who wins a race. Losing means someone else already committed this key.
                if (!transfers.insertIfAbsent(transfer)) {
                    return replay(transfers.findByIdempotencyKey(cmd.idempotencyKey()).orElseThrow(), cmd);
                }

                accounts.save(from);
                accounts.save(to);
                ledger.append(new LedgerEntry(UUID.randomUUID().toString(), transferId, from.id(),
                        EntryType.DEBIT, cmd.amount(), fromAfter, now));
                ledger.append(new LedgerEntry(UUID.randomUUID().toString(), transferId, to.id(),
                        EntryType.CREDIT, cmd.amount(), toAfter, now));
                return transfer;
            } finally {
                second.unlock();
            }
        } finally {
            first.unlock();
        }
    }
}
