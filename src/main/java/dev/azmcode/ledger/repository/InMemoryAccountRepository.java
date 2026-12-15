package dev.azmcode.ledger.repository;

import dev.azmcode.ledger.domain.Account;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryAccountRepository implements AccountRepository {
    private final Map<String, Account> accounts = new ConcurrentHashMap<>();

    @Override public void save(Account account) { accounts.put(account.id(), account); }

    @Override public boolean createIfAbsent(Account account) { return accounts.putIfAbsent(account.id(), account) == null; }

    @Override public Optional<Account> findById(String id) { return Optional.ofNullable(accounts.get(id)); }

    @Override public Optional<Account> findByIdForUpdate(String id) { return findById(id); }
}
