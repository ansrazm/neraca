package dev.azmcode.ledger.service;

import dev.azmcode.ledger.domain.Account;
import dev.azmcode.ledger.domain.AccountAlreadyExistsException;
import dev.azmcode.ledger.domain.AccountNotFoundException;
import dev.azmcode.ledger.domain.LedgerEntry;
import dev.azmcode.ledger.domain.Money;
import dev.azmcode.ledger.repository.AccountRepository;
import dev.azmcode.ledger.repository.LedgerRepository;
import java.util.List;

public class AccountService {

    private final AccountRepository accounts;
    private final LedgerRepository ledger;

    public AccountService(AccountRepository accounts, LedgerRepository ledger) {
        this.accounts = accounts;
        this.ledger = ledger;
    }

    /** Opens a new account. Never overwrites: an existing id is rejected, so a balance cannot be reset by accident. */
    public Account open(String id, Money openingBalance) {
        if (openingBalance.amount().signum() < 0) {
            throw new IllegalArgumentException("opening balance must not be negative");
        }
        Account account = new Account(id, openingBalance);
        if (!accounts.createIfAbsent(account)) {
            throw new AccountAlreadyExistsException(id);
        }
        return account;
    }

    public Account get(String id) {
        return accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id));
    }

    public List<LedgerEntry> entries(String id) {
        get(id); // 404 for unknown accounts instead of an empty list
        return ledger.findByAccountId(id);
    }
}
