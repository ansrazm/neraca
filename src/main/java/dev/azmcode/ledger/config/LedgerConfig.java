package dev.azmcode.ledger.config;

import dev.azmcode.ledger.repository.*;
import dev.azmcode.ledger.service.AccountService;
import dev.azmcode.ledger.service.Atomic;
import dev.azmcode.ledger.service.TransferService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Wires the framework-free domain and service classes as Spring beans.
 * The domain layer stays annotation-free. The in-memory repositories are the default;
 * the "postgres" profile swaps them for the JDBC ones (see PostgresConfig).
 */
@Configuration
public class LedgerConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    @Profile("!postgres")
    AccountRepository accountRepository() {
        return new InMemoryAccountRepository();
    }

    @Bean
    @Profile("!postgres")
    TransferRepository transferRepository() {
        return new InMemoryTransferRepository();
    }

    @Bean
    @Profile("!postgres")
    LedgerRepository ledgerRepository() {
        return new InMemoryLedgerRepository();
    }

    /** In-memory repositories need no transaction; the postgres profile supplies a real one. */
    @Bean
    @Profile("!postgres")
    Atomic atomic() {
        return Atomic.NONE;
    }

    @Bean
    AccountService accountService(AccountRepository accounts, LedgerRepository ledger) {
        return new AccountService(accounts, ledger);
    }

    @Bean
    TransferService transferService(AccountRepository accounts, TransferRepository transfers,
                                    LedgerRepository ledger, Clock clock, Atomic atomic) {
        return new TransferService(accounts, transfers, ledger, clock, atomic);
    }
}
