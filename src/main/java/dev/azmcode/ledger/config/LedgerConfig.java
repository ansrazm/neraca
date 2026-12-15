package dev.azmcode.ledger.config;

import dev.azmcode.ledger.repository.*;
import dev.azmcode.ledger.service.AccountService;
import dev.azmcode.ledger.service.TransferService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the framework-free domain and service classes as Spring beans.
 * The domain layer stays annotation-free; swapping the in-memory repositories for
 * PostgreSQL-backed ones later only changes this class.
 */
@Configuration
public class LedgerConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    AccountRepository accountRepository() {
        return new InMemoryAccountRepository();
    }

    @Bean
    TransferRepository transferRepository() {
        return new InMemoryTransferRepository();
    }

    @Bean
    LedgerRepository ledgerRepository() {
        return new InMemoryLedgerRepository();
    }

    @Bean
    AccountService accountService(AccountRepository accounts, LedgerRepository ledger) {
        return new AccountService(accounts, ledger);
    }

    @Bean
    TransferService transferService(AccountRepository accounts, TransferRepository transfers,
                                    LedgerRepository ledger, Clock clock) {
        return new TransferService(accounts, transfers, ledger, clock);
    }
}
