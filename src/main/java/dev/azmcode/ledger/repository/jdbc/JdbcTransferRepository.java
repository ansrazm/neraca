package dev.azmcode.ledger.repository.jdbc;

import dev.azmcode.ledger.domain.Money;
import dev.azmcode.ledger.domain.Transfer;
import dev.azmcode.ledger.repository.TransferRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * PostgreSQL-backed transfers. {@code UNIQUE(idempotency_key)} is the idempotency guard: when two requests
 * race on one key, the second INSERT waits for the first to finish, then does nothing (0 rows).
 */
public class JdbcTransferRepository implements TransferRepository {

    private static final String COLUMNS =
            "id, idempotency_key, from_account_id, to_account_id, amount, currency, created_at";

    static final String INSERT_IF_ABSENT =
            "INSERT INTO transfers (id, idempotency_key, from_account_id, to_account_id, amount, currency, created_at) "
                    + "VALUES (CAST(? AS uuid), ?, ?, ?, ?, ?, ?) ON CONFLICT (idempotency_key) DO NOTHING";
    static final String BY_KEY =
            "SELECT " + COLUMNS + " FROM transfers WHERE idempotency_key = ?";
    static final String ALL =
            "SELECT " + COLUMNS + " FROM transfers ORDER BY created_at, id";

    private static final RowMapper<Transfer> MAPPER = (rs, row) -> new Transfer(
            rs.getString("id"),
            rs.getString("idempotency_key"),
            rs.getString("from_account_id"),
            rs.getString("to_account_id"),
            new Money(rs.getBigDecimal("amount"), rs.getString("currency")),
            rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    public JdbcTransferRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean insertIfAbsent(Transfer t) {
        return jdbc.update(INSERT_IF_ABSENT, t.id(), t.idempotencyKey(), t.fromAccountId(), t.toAccountId(),
                t.amount().amount(), t.amount().currency(),
                OffsetDateTime.ofInstant(t.createdAt(), ZoneOffset.UTC)) == 1;
    }

    @Override
    public Optional<Transfer> findByIdempotencyKey(String key) {
        return jdbc.query(BY_KEY, MAPPER, key).stream().findFirst();
    }

    @Override
    public List<Transfer> findAll() {
        return jdbc.query(ALL, MAPPER);
    }
}
