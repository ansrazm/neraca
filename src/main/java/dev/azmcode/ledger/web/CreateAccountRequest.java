package dev.azmcode.ledger.web;

import java.math.BigDecimal;

public record CreateAccountRequest(String id, BigDecimal openingBalance, String currency) {
}
