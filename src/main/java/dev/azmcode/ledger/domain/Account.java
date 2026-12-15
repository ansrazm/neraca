package dev.azmcode.ledger.domain;

import java.util.concurrent.locks.ReentrantLock;

/**
 * Account with a mutable balance guarded by its own lock.
 * Callers must hold the lock (see TransferService) before calling debit/credit.
 */
public final class Account {

    private final String id;
    private final String currency;
    private final ReentrantLock lock = new ReentrantLock();
    private Money balance;

    public Account(String id, Money openingBalance) {
        this.id = id;
        this.currency = openingBalance.currency();
        this.balance = openingBalance;
    }

    public String id() { return id; }

    public String currency() { return currency; }

    public void lock() { lock.lock(); }

    public void unlock() { lock.unlock(); }

    public Money balance() {
        lock.lock();
        try {
            return balance;
        } finally {
            lock.unlock();
        }
    }

    public Money debit(Money amount) {
        requireLocked();
        if (balance.compareTo(amount) < 0) {
            throw new InsufficientFundsException(id, balance, amount);
        }
        balance = balance.minus(amount);
        return balance;
    }

    public Money credit(Money amount) {
        requireLocked();
        balance = balance.plus(amount);
        return balance;
    }

    private void requireLocked() {
        if (!lock.isHeldByCurrentThread()) {
            throw new IllegalStateException("account " + id + " must be locked before mutation");
        }
    }
}
