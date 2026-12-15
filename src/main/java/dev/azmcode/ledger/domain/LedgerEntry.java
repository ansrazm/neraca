package dev.azmcode.ledger.domain;

import java.time.Instant;

/** One immutable line of the append-only ledger. Every transfer produces one DEBIT and one CREDIT. */
public record LedgerEntry(
        String id,
        String transferId,
        String accountId,
        EntryType type,
        Money amount,
        Money balanceAfter,
        Instant createdAt) {
}
