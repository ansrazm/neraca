package dev.azmcode.ledger.config;

import dev.azmcode.ledger.repository.AccountRepository;
import dev.azmcode.ledger.repository.LedgerRepository;
import dev.azmcode.ledger.repository.TransferRepository;
import dev.azmcode.ledger.repository.jdbc.JdbcAccountRepository;
import dev.azmcode.ledger.repository.jdbc.JdbcLedgerRepository;
import dev.azmcode.ledger.repository.jdbc.JdbcTransferRepository;
import dev.azmcode.ledger.service.Atomic;
import java.util.function.Supplier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** PostgreSQL-backed repositories and transactions, active only with the "postgres" profile. */
@Configuration
@Profile("postgres")
public class PostgresConfig {

    @Bean
    AccountRepository accountRepository(JdbcTemplate jdbc) {
        return new JdbcAccountRepository(jdbc);
    }

    @Bean
    TransferRepository transferRepository(JdbcTemplate jdbc) {
        return new JdbcTransferRepository(jdbc);
    }

    @Bean
    LedgerRepository ledgerRepository(JdbcTemplate jdbc) {
        return new JdbcLedgerRepository(jdbc);
    }

    /**
     * One database transaction per transfer (READ COMMITTED, the PostgreSQL default). Any RuntimeException
     * rolls everything back: balances, the transfer row and the ledger entries move together or not at all.
     */
    @Bean
    Atomic atomic(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        return new Atomic() {
            @Override
            public <T> T execute(Supplier<T> work) {
                return template.execute(status -> work.get());
            }
        };
    }
}
