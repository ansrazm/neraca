package dev.azmcode.ledger.web;

import java.math.BigDecimal;

public record TransferRequest(String fromAccountId, String toAccountId, BigDecimal amount, String currency) {
}
