package dev.azmcode.ledger.repository;

import dev.azmcode.ledger.domain.Account;
import java.util.Optional;

public interface AccountRepository {
    void save(Account account);

    /** Atomically stores the account only if its id is free. Returns false if the id already exists. */
    boolean createIfAbsent(Account account);

    Optional<Account> findById(String id);

    /**
     * Like {@link #findById} but takes a row lock that is held until the surrounding transaction ends.
     * Callers that lock several accounts must do so in ascending id order to avoid deadlocks.
     * Must run inside a transaction: in autocommit mode the lock is released immediately.
     * The in-memory implementation has nothing to lock here (accounts carry their own lock).
     */
    Optional<Account> findByIdForUpdate(String id);
}
