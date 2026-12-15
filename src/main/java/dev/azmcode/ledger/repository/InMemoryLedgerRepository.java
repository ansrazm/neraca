package dev.azmcode.ledger.repository;

import dev.azmcode.ledger.domain.LedgerEntry;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class InMemoryLedgerRepository implements LedgerRepository {
    private final List<LedgerEntry> entries = new CopyOnWriteArrayList<>();

    @Override public void append(LedgerEntry entry) { entries.add(entry); }

    @Override public List<LedgerEntry> findByAccountId(String accountId) {
        return entries.stream().filter(e -> e.accountId().equals(accountId)).toList();
    }

    @Override public List<LedgerEntry> findAll() { return List.copyOf(entries); }
}
