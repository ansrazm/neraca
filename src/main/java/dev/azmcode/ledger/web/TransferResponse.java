package dev.azmcode.ledger.web;

import dev.azmcode.ledger.domain.Transfer;
import java.math.BigDecimal;
import java.time.Instant;

public record TransferResponse(
        String id,
        String idempotencyKey,
        String fromAccountId,
        String toAccountId,
        BigDecimal amount,
        String currency,
        Instant createdAt) {

    static TransferResponse from(Transfer t) {
        return new TransferResponse(t.id(), t.idempotencyKey(), t.fromAccountId(), t.toAccountId(),
                t.amount().amount(), t.amount().currency(), t.createdAt());
    }
}
