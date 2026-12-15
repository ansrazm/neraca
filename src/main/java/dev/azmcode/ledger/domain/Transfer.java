package dev.azmcode.ledger.domain;

import java.time.Instant;

public record Transfer(
        String id,
        String idempotencyKey,
        String fromAccountId,
        String toAccountId,
        Money amount,
        Instant createdAt) {

    /** True if a retry carries exactly the same business payload as this transfer. */
    public boolean matches(TransferCommand cmd) {
        return fromAccountId.equals(cmd.fromAccountId())
                && toAccountId.equals(cmd.toAccountId())
                && amount.equals(cmd.amount());
    }
}
