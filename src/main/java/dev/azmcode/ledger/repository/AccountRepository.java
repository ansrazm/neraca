package dev.azmcode.ledger.repository;

import dev.azmcode.ledger.domain.Account;
import java.util.Optional;

public interface AccountRepository {
    void save(Account account);

    /** Atomically stores the account only if its id is free. Returns false if the id already exists. */
    boolean createIfAbsent(Account account);

    Optional<Account> findById(String id);
}
