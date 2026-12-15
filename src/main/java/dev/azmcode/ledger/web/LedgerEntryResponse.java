package dev.azmcode.ledger.web;

import dev.azmcode.ledger.domain.EntryType;
import dev.azmcode.ledger.domain.LedgerEntry;
import java.math.BigDecimal;
import java.time.Instant;

public record LedgerEntryResponse(
        String id,
        String transferId,
        String accountId,
        EntryType type,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String currency,
        Instant createdAt) {

    static LedgerEntryResponse from(LedgerEntry e) {
        return new LedgerEntryResponse(e.id(), e.transferId(), e.accountId(), e.type(),
                e.amount().amount(), e.balanceAfter().amount(), e.amount().currency(), e.createdAt());
    }
}
