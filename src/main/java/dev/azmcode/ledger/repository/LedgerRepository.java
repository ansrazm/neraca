package dev.azmcode.ledger.repository;

import dev.azmcode.ledger.domain.LedgerEntry;
import java.util.List;

/** Append-only: there is deliberately no update or delete method. */
public interface LedgerRepository {
    void append(LedgerEntry entry);
    List<LedgerEntry> findByAccountId(String accountId);
    List<LedgerEntry> findAll();
}
