package dev.azmcode.ledger.domain;

public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException(String accountId, Money balance, Money requested) {
        super("insufficient funds in " + accountId + ": balance " + balance + ", requested " + requested);
    }
}
