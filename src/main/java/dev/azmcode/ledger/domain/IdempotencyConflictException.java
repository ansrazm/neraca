package dev.azmcode.ledger.domain;

/** Same idempotency key was reused with a different payload. Maps to HTTP 409/422 in the web layer. */
public class IdempotencyConflictException extends RuntimeException {
    public IdempotencyConflictException(String key) {
        super("idempotency key reused with a different request: " + key);
    }
}
