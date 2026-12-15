package dev.azmcode.ledger.repository;

import dev.azmcode.ledger.domain.Account;
import java.util.Optional;

public interface AccountRepository {
    void save(Account account);
    Optional<Account> findById(String id);
}
