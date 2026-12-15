package dev.azmcode.ledger.repository.jdbc;

import dev.azmcode.ledger.domain.EntryType;
import dev.azmcode.ledger.domain.LedgerEntry;
import dev.azmcode.ledger.domain.Money;
import dev.azmcode.ledger.repository.LedgerRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * PostgreSQL-backed ledger. Append-only: the table's triggers reject UPDATE and DELETE.
 * An entry references its transfer (foreign key), so the transfer row must be inserted first.
 */
public class JdbcLedgerRepository implements LedgerRepository {

    private static final String COLUMNS =
            "id, transfer_id, account_id, type, amount, balance_after, currency, created_at";

    static final String INSERT =
            "INSERT INTO ledger_entries (id, transfer_id, account_id, type, amount, balance_after, currency, created_at) "
                    + "VALUES (CAST(? AS uuid), CAST(? AS uuid), ?, ?, ?, ?, ?, ?)";
    static final String BY_ACCOUNT =
            "SELECT " + COLUMNS + " FROM ledger_entries WHERE account_id = ? ORDER BY seq";
    static final String ALL =
            "SELECT " + COLUMNS + " FROM ledger_entries ORDER BY seq";

    private static final RowMapper<LedgerEntry> MAPPER = (rs, row) -> {
        String currency = rs.getString("currency");
        return new LedgerEntry(
                rs.getString("id"),
                rs.getString("transfer_id"),
                rs.getString("account_id"),
                EntryType.valueOf(rs.getString("type")),
                new Money(rs.getBigDecimal("amount"), currency),
                new Money(rs.getBigDecimal("balance_after"), currency),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    };

    private final JdbcTemplate jdbc;

    public JdbcLedgerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void append(LedgerEntry e) {
        jdbc.update(INSERT, e.id(), e.transferId(), e.accountId(), e.type().name(),
                e.amount().amount(), e.balanceAfter().amount(), e.amount().currency(),
                OffsetDateTime.ofInstant(e.createdAt(), ZoneOffset.UTC));
    }

    @Override
    public List<LedgerEntry> findByAccountId(String accountId) {
        return jdbc.query(BY_ACCOUNT, MAPPER, accountId);
    }

    @Override
    public List<LedgerEntry> findAll() {
        return jdbc.query(ALL, MAPPER);
    }
}
