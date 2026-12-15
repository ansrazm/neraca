package dev.azmcode.ledger.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.azmcode.ledger.domain.IdempotencyConflictException;
import dev.azmcode.ledger.domain.InsufficientFundsException;
import dev.azmcode.ledger.domain.Money;
import dev.azmcode.ledger.domain.Transfer;
import dev.azmcode.ledger.domain.TransferCommand;
import dev.azmcode.ledger.service.AccountService;
import dev.azmcode.ledger.service.TransferService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the real service against a real PostgreSQL (Flyway schema, JDBC repositories, row locks, transactions).
 * Skipped when Docker is not available. Each test uses its own account ids and idempotency keys because the
 * container and the Spring context are shared by all tests in this class.
 */
@SpringBootTest
@ActiveProfiles("postgres")
@Testcontainers(disabledWithoutDocker = true)
class PostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    AccountService accounts;
    @Autowired
    TransferService transfers;
    @Autowired
    JdbcTemplate jdbc;

    private static Money idr(String amount) {
        return Money.of(amount, "IDR");
    }

    private static TransferCommand cmd(String key, String from, String to, String amount) {
        return new TransferCommand(key, from, to, idr(amount));
    }

    private BigDecimal balance(String id) {
        return jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, id);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void transferSurvivesInTheDatabaseWithBalancedEntries() {
        accounts.open("pg1-a", idr("1000"));
        accounts.open("pg1-b", idr("0"));

        Transfer t = transfers.transfer(cmd("pg1-key", "pg1-a", "pg1-b", "250"));

        assertNotNull(t.id());
        assertEquals(0, balance("pg1-a").compareTo(new BigDecimal("750")));
        assertEquals(0, balance("pg1-b").compareTo(new BigDecimal("250")));
        assertEquals(1, count("SELECT count(*) FROM ledger_entries WHERE account_id = 'pg1-a' AND type = 'DEBIT'"));
        assertEquals(1, count("SELECT count(*) FROM ledger_entries WHERE account_id = 'pg1-b' AND type = 'CREDIT'"));
    }

    @Test
    void failedTransferLeavesNoRows() {
        accounts.open("pg2-a", idr("100"));
        accounts.open("pg2-b", idr("0"));

        assertThrows(InsufficientFundsException.class,
                () -> transfers.transfer(cmd("pg2-key", "pg2-a", "pg2-b", "999")));

        assertEquals(0, balance("pg2-a").compareTo(new BigDecimal("100")));
        assertEquals(0, count("SELECT count(*) FROM transfers WHERE idempotency_key = 'pg2-key'"));
        assertEquals(0, count("SELECT count(*) FROM ledger_entries WHERE account_id IN ('pg2-a','pg2-b')"));
    }

    @Test
    void replayReturnsSameTransferAndDifferentPayloadConflicts() {
        accounts.open("pg3-a", idr("1000"));
        accounts.open("pg3-b", idr("0"));

        Transfer first = transfers.transfer(cmd("pg3-key", "pg3-a", "pg3-b", "100"));
        Transfer again = transfers.transfer(cmd("pg3-key", "pg3-a", "pg3-b", "100"));

        assertEquals(first.id(), again.id());
        assertEquals(0, balance("pg3-a").compareTo(new BigDecimal("900")));
        assertThrows(IdempotencyConflictException.class,
                () -> transfers.transfer(cmd("pg3-key", "pg3-a", "pg3-b", "101")));
    }

    @Test
    void manyThreadsReplayingOneKeyExecuteExactlyOnce() throws Exception {
        accounts.open("pg4-a", idr("1000"));
        accounts.open("pg4-b", idr("0"));
        int threads = 30;

        List<Transfer> results = runConcurrently(threads,
                i -> transfers.transfer(cmd("pg4-key", "pg4-a", "pg4-b", "10")));

        Set<String> ids = new HashSet<>();
        results.forEach(t -> ids.add(t.id()));
        assertEquals(1, ids.size(), "every caller must see the same transfer");
        assertEquals(1, count("SELECT count(*) FROM transfers WHERE idempotency_key = 'pg4-key'"));
        assertEquals(0, balance("pg4-a").compareTo(new BigDecimal("990")));
        assertEquals(0, balance("pg4-b").compareTo(new BigDecimal("10")));
    }

    @Test
    void oppositeTransfersDoNotDeadlockAndConserveTotal() throws Exception {
        accounts.open("pg5-a", idr("5000"));
        accounts.open("pg5-b", idr("5000"));
        int threads = 40;

        runConcurrently(threads, i -> i % 2 == 0
                ? transfers.transfer(cmd("pg5-k" + i, "pg5-a", "pg5-b", "5"))
                : transfers.transfer(cmd("pg5-k" + i, "pg5-b", "pg5-a", "5")));

        BigDecimal total = balance("pg5-a").add(balance("pg5-b"));
        assertEquals(0, total.compareTo(new BigDecimal("10000")));
        assertEquals(threads, count("SELECT count(*) FROM transfers WHERE idempotency_key LIKE 'pg5-k%'"));
        assertEquals(threads * 2, count("SELECT count(*) FROM ledger_entries WHERE account_id IN ('pg5-a','pg5-b')"));
    }

    @Test
    void racingOverdrawNeverGoesNegative() throws Exception {
        accounts.open("pg6-a", idr("100"));
        accounts.open("pg6-b", idr("0"));
        int threads = 20; // each asks for 30, so at most 3 can succeed

        List<Boolean> outcomes = runConcurrently(threads, i -> {
            try {
                transfers.transfer(cmd("pg6-k" + i, "pg6-a", "pg6-b", "30"));
                return true;
            } catch (InsufficientFundsException e) {
                return false;
            }
        });

        long ok = outcomes.stream().filter(b -> b).count();
        assertEquals(3, ok);
        assertEquals(0, balance("pg6-a").compareTo(new BigDecimal("10")));
        assertTrue(balance("pg6-a").signum() >= 0);
    }

    /** Starts all tasks at the same moment and fails the test on a deadlock (timeout) or any unexpected error. */
    private <T> List<T> runConcurrently(int threads, java.util.function.IntFunction<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int n = i;
            futures.add(pool.submit(() -> {
                start.await();
                return task.apply(n);
            }));
        }
        start.countDown();
        List<T> results = new ArrayList<>();
        try {
            for (Future<T> f : futures) {
                results.add(f.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
        return results;
    }
}
