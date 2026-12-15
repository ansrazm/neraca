package dev.azmcode.ledger.domain;

public class AccountAlreadyExistsException extends RuntimeException {
    public AccountAlreadyExistsException(String accountId) { super("account already exists: " + accountId); }
}
