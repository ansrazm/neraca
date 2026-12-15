package dev.azmcode.ledger.config;

import dev.azmcode.ledger.repository.AccountRepository;
import dev.azmcode.ledger.repository.LedgerRepository;
import dev.azmcode.ledger.repository.jdbc.JdbcAccountRepository;
import dev.azmcode.ledger.repository.jdbc.JdbcLedgerRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

/** PostgreSQL-backed repositories, active only with the "postgres" profile. */
@Configuration
@Profile("postgres")
public class PostgresConfig {

    @Bean
    AccountRepository accountRepository(JdbcTemplate jdbc) {
        return new JdbcAccountRepository(jdbc);
    }

    @Bean
    LedgerRepository ledgerRepository(JdbcTemplate jdbc) {
        return new JdbcLedgerRepository(jdbc);
    }
}
