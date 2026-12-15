package dev.azmcode.ledger.repository.jdbc;

import dev.azmcode.ledger.domain.Account;
import dev.azmcode.ledger.domain.Money;
import dev.azmcode.ledger.repository.AccountRepository;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** PostgreSQL-backed accounts. Balances live in the {@code accounts} table, guarded by its CHECK (balance >= 0). */
public class JdbcAccountRepository implements AccountRepository {

    static final String SELECT = "SELECT id, currency, balance FROM accounts WHERE id = ?";
    static final String SELECT_FOR_UPDATE = SELECT + " FOR UPDATE";
    static final String INSERT_IF_ABSENT =
            "INSERT INTO accounts (id, currency, balance) VALUES (?, ?, ?) ON CONFLICT (id) DO NOTHING";
    static final String UPSERT =
            "INSERT INTO accounts (id, currency, balance) VALUES (?, ?, ?) "
                    + "ON CONFLICT (id) DO UPDATE SET balance = EXCLUDED.balance";

    private static final RowMapper<Account> MAPPER = (rs, row) -> new Account(
            rs.getString("id"),
            new Money(rs.getBigDecimal("balance"), rs.getString("currency")));

    private final JdbcTemplate jdbc;

    public JdbcAccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(Account account) {
        Money balance = account.balance();
        jdbc.update(UPSERT, account.id(), account.currency(), balance.amount());
    }

    @Override
    public boolean createIfAbsent(Account account) {
        Money balance = account.balance();
        // The primary key decides atomically, so two concurrent opens of one id can never both succeed.
        return jdbc.update(INSERT_IF_ABSENT, account.id(), account.currency(), balance.amount()) == 1;
    }

    @Override
    public Optional<Account> findById(String id) {
        return jdbc.query(SELECT, MAPPER, id).stream().findFirst();
    }

    @Override
    public Optional<Account> findByIdForUpdate(String id) {
        return jdbc.query(SELECT_FOR_UPDATE, MAPPER, id).stream().findFirst();
    }
}
