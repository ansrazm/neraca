package dev.azmcode.ledger.web;

import dev.azmcode.ledger.domain.Account;
import java.math.BigDecimal;

public record AccountResponse(String id, BigDecimal balance, String currency) {

    static AccountResponse from(Account account) {
        return new AccountResponse(account.id(), account.balance().amount(), account.currency());
    }
}
