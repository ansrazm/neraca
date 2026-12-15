package dev.azmcode.ledger.domain;

import java.util.Objects;

public record TransferCommand(String idempotencyKey, String fromAccountId, String toAccountId, Money amount) {

    public TransferCommand {
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(fromAccountId, "fromAccountId");
        Objects.requireNonNull(toAccountId, "toAccountId");
        Objects.requireNonNull(amount, "amount");
        if (idempotencyKey.isBlank()) {
            throw new InvalidTransferException("idempotency key is required");
        }
        if (fromAccountId.equals(toAccountId)) {
            throw new InvalidTransferException("cannot transfer to the same account");
        }
        if (!amount.isPositive()) {
            throw new InvalidTransferException("amount must be positive");
        }
    }
}
