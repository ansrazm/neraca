package dev.azmcode.ledger.config;

import dev.azmcode.ledger.repository.*;
import dev.azmcode.ledger.service.AccountService;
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

    // TEMPORARY: transfers stay in-memory-only until the JDBC transfer path lands (patch 2b-2b).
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

    @Bean
    AccountService accountService(AccountRepository accounts, LedgerRepository ledger) {
        return new AccountService(accounts, ledger);
    }

    @Bean
    @Profile("!postgres")
    TransferService transferService(AccountRepository accounts, TransferRepository transfers,
                                    LedgerRepository ledger, Clock clock) {
        return new TransferService(accounts, transfers, ledger, clock);
    }
}
