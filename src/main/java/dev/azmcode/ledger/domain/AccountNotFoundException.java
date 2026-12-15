package dev.azmcode.ledger.domain;

public class AccountNotFoundException extends RuntimeException {
    public AccountNotFoundException(String accountId) { super("account not found: " + accountId); }
}
