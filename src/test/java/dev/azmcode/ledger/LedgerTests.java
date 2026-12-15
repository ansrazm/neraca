package dev.azmcode.ledger;

import dev.azmcode.ledger.domain.*;
import dev.azmcode.ledger.repository.*;
import dev.azmcode.ledger.service.Atomic;
import dev.azmcode.ledger.service.TransferService;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Dependency-free test runner (Maven Central is not reachable in the sandbox where this was written).
 * Phase 2 replaces this with JUnit 5; the scenarios stay the same.
 */
public class LedgerTests {

    // ---- fixtures -------------------------------------------------------
    static AccountRepository accounts;
    static TransferRepository transfers;
    static LedgerRepository ledger;
    static TransferService service;

    static void setUp() {
        accounts = new InMemoryAccountRepository();
        transfers = new InMemoryTransferRepository();
        ledger = new InMemoryLedgerRepository();
        service = new TransferService(accounts, transfers, ledger, Clock.systemUTC());
    }

    static Money idr(String v) { return Money.of(v, "IDR"); }

    static void open(String id, String balance) { accounts.save(new Account(id, idr(balance))); }

    static Money balanceOf(String id) { return accounts.findById(id).orElseThrow().balance(); }

    static TransferCommand cmd(String key, String from, String to, String amount) {
        return new TransferCommand(key, from, to, idr(amount));
    }

    // ---- assertions -----------------------------------------------------
    static void check(boolean cond, String msg) { if (!cond) throw new AssertionError(msg); }

    static void eq(Object expected, Object actual, String msg) {
        if (!expected.equals(actual)) throw new AssertionError(msg + " expected=" + expected + " actual=" + actual);
    }

    static <T extends Throwable> void throwsA(Class<T> type, Runnable r, String msg) {
        try {
            r.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) return;
            throw new AssertionError(msg + ": wrong exception " + t);
        }
        throw new AssertionError(msg + ": no exception thrown");
    }

    static void assertLedgerBalanced() {
        BigDecimal debit = BigDecimal.ZERO, credit = BigDecimal.ZERO;
        for (LedgerEntry e : ledger.findAll()) {
            if (e.type() == EntryType.DEBIT) debit = debit.add(e.amount().amount());
            else credit = credit.add(e.amount().amount());
        }
        eq(debit, credit, "sum(DEBIT) must equal sum(CREDIT)");
    }

    // ---- tests ----------------------------------------------------------
    public static void main(String[] args) {
        System.exit(runAll() == 0 ? 0 : 1);
    }

    /** Runs every scenario and returns the number of failures (used by main and by the JUnit bridge). */
    public static int runAll() {
        Map<String, Runnable> tests = new LinkedHashMap<>();

        tests.put("transfer moves money and writes balanced double entries", () -> {
            open("A", "1000.00"); open("B", "50.00");
            service.transfer(cmd("k1", "A", "B", "250.00"));
            eq(idr("750.00"), balanceOf("A"), "A balance");
            eq(idr("300.00"), balanceOf("B"), "B balance");
            eq(2, ledger.findAll().size(), "entries written");
            eq(EntryType.DEBIT, ledger.findByAccountId("A").get(0).type(), "A entry type");
            eq(idr("750.00"), ledger.findByAccountId("A").get(0).balanceAfter(), "A balanceAfter");
            eq(EntryType.CREDIT, ledger.findByAccountId("B").get(0).type(), "B entry type");
            assertLedgerBalanced();
        });

        tests.put("insufficient funds leaves balances and ledger untouched", () -> {
            open("A", "100.00"); open("B", "0.00");
            throwsA(InsufficientFundsException.class, () -> service.transfer(cmd("k1", "A", "B", "100.01")), "overdraw");
            eq(idr("100.00"), balanceOf("A"), "A balance");
            eq(idr("0.00"), balanceOf("B"), "B balance");
            eq(0, ledger.findAll().size(), "no ledger entries");
            check(transfers.findByIdempotencyKey("k1").isEmpty(), "failed transfer must not be recorded");
        });

        tests.put("exact balance can be transferred (balance becomes zero)", () -> {
            open("A", "100.00"); open("B", "0.00");
            service.transfer(cmd("k1", "A", "B", "100.00"));
            eq(idr("0.00"), balanceOf("A"), "A balance");
        });

        tests.put("idempotent replay returns same transfer and moves money once", () -> {
            open("A", "1000.00"); open("B", "0.00");
            Transfer t1 = service.transfer(cmd("k1", "A", "B", "100.00"));
            Transfer t2 = service.transfer(cmd("k1", "A", "B", "100.00"));
            eq(t1.id(), t2.id(), "same transfer id");
            eq(idr("900.00"), balanceOf("A"), "A balance");
            eq(2, ledger.findAll().size(), "entries written once");
        });

        tests.put("same key with different payload is rejected", () -> {
            open("A", "1000.00"); open("B", "0.00");
            service.transfer(cmd("k1", "A", "B", "100.00"));
            throwsA(IdempotencyConflictException.class,
                    () -> service.transfer(cmd("k1", "A", "B", "200.00")), "different amount");
            eq(idr("900.00"), balanceOf("A"), "A balance unchanged by conflict");
        });

        tests.put("invalid commands are rejected", () -> {
            throwsA(InvalidTransferException.class, () -> cmd("k", "A", "A", "10.00"), "same account");
            throwsA(InvalidTransferException.class, () -> cmd("k", "A", "B", "0.00"), "zero amount");
            throwsA(InvalidTransferException.class, () -> cmd("k", "A", "B", "-5.00"), "negative amount");
            throwsA(InvalidTransferException.class, () -> cmd(" ", "A", "B", "5.00"), "blank key");
        });

        tests.put("unknown account and currency mismatch are rejected", () -> {
            open("A", "100.00");
            throwsA(AccountNotFoundException.class, () -> service.transfer(cmd("k1", "A", "ZZZ", "10.00")), "unknown to");
            accounts.save(new Account("U", Money.of("100.00", "USD")));
            throwsA(InvalidTransferException.class, () -> service.transfer(cmd("k2", "A", "U", "10.00")), "currency");
            eq(0, ledger.findAll().size(), "no entries");
        });

        tests.put("money rejects sub-cent precision and keeps scale 2", () -> {
            throwsA(IllegalArgumentException.class, () -> Money.of("10.005", "IDR"), "3 decimals");
            eq(idr("10.00"), Money.of("10", "IDR"), "10 equals 10.00");
            eq(idr("10.50"), Money.of("10.500", "IDR"), "trailing zeros ok");
            check(!"0.30".equals(new BigDecimal(0.1 + 0.2).toPlainString()), "sanity: double is unsafe");
            eq(idr("0.30"), idr("0.10").plus(idr("0.20")), "BigDecimal arithmetic is exact");
        });

        tests.put("concurrent opposite transfers: no deadlock, total conserved", () -> {
            open("A", "100000.00"); open("B", "100000.00");
            int threads = 64, perThread = 200;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int id = t;
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < perThread; i++) {
                        boolean forward = (id + i) % 2 == 0;
                        service.transfer(cmd("k-" + id + "-" + i, forward ? "A" : "B", forward ? "B" : "A", "1.00"));
                    }
                    return null;
                }));
            }
            start.countDown();
            try {
                for (Future<?> f : futures) f.get(30, TimeUnit.SECONDS); // timeout would reveal a deadlock
            } catch (TimeoutException e) {
                throw new AssertionError("deadlock suspected: transfers did not finish in 30s");
            } catch (Exception e) {
                throw new AssertionError("worker failed: " + e);
            } finally {
                pool.shutdownNow();
            }
            eq(idr("200000.00"), balanceOf("A").plus(balanceOf("B")), "money conserved");
            eq(threads * perThread * 2, ledger.findAll().size(), "2 entries per transfer");
            assertLedgerBalanced();
        });

        tests.put("concurrent same idempotency key executes exactly once", () -> {
            open("A", "1000.00"); open("B", "0.00");
            int threads = 50;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Transfer>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return service.transfer(cmd("same-key", "A", "B", "10.00"));
                }));
            }
            start.countDown();
            try {
                String firstId = null;
                for (Future<Transfer> f : futures) {
                    String id = f.get(10, TimeUnit.SECONDS).id();
                    if (firstId == null) firstId = id;
                    eq(firstId, id, "all callers get the same transfer");
                }
            } catch (Exception e) {
                throw new AssertionError("worker failed: " + e);
            } finally {
                pool.shutdownNow();
            }
            eq(idr("990.00"), balanceOf("A"), "debited once");
            eq(1, transfers.findAll().size(), "one transfer stored");
            eq(2, ledger.findAll().size(), "one debit + one credit");
        });

        tests.put("concurrent overdraw: balance never goes negative", () -> {
            open("A", "100.00"); open("B", "0.00");
            int threads = 40;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger ok = new AtomicInteger(), rejected = new AtomicInteger();
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int id = t;
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        service.transfer(cmd("k" + id, "A", "B", "10.00"));
                        ok.incrementAndGet();
                    } catch (InsufficientFundsException e) {
                        rejected.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            try {
                for (Future<?> f : futures) f.get(10, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new AssertionError("worker failed: " + e);
            } finally {
                pool.shutdownNow();
            }
            eq(10, ok.get(), "exactly 10 transfers of 10.00 fit in 100.00");
            eq(30, rejected.get(), "rest rejected");
            eq(idr("0.00"), balanceOf("A"), "A drained, not negative");
            eq(idr("100.00"), balanceOf("B"), "B received everything");
        });

        tests.put("accounts are locked in ascending id order whichever side sends", () -> {
            List<String> order = new CopyOnWriteArrayList<>();
            AccountRepository spy = new InMemoryAccountRepository() {
                @Override public java.util.Optional<Account> findByIdForUpdate(String id) {
                    order.add(id);
                    return super.findByIdForUpdate(id);
                }
            };
            TransferService svc = new TransferService(spy, transfers, ledger, Clock.systemUTC());
            spy.save(new Account("A", idr("100.00"))); spy.save(new Account("B", idr("100.00")));
            svc.transfer(cmd("k1", "A", "B", "1.00"));
            svc.transfer(cmd("k2", "B", "A", "1.00"));
            eq(List.of("A", "B", "A", "B"), order, "lock order is A then B in both directions");
        });

        tests.put("whole transfer runs inside one atomic unit", () -> {
            AtomicInteger runs = new AtomicInteger();
            Atomic spy = new Atomic() {
                @Override public <T> T execute(java.util.function.Supplier<T> work) {
                    runs.incrementAndGet();
                    return work.get();
                }
            };
            TransferService svc = new TransferService(accounts, transfers, ledger, Clock.systemUTC(), spy);
            open("A", "100.00"); open("B", "0.00");
            svc.transfer(cmd("k1", "A", "B", "10.00"));
            throwsA(InsufficientFundsException.class, () -> svc.transfer(cmd("k2", "A", "B", "999.00")), "overdraw");
            eq(2, runs.get(), "one atomic unit per transfer call, failed ones included");
        });

        tests.put("lost idempotency race returns the winner and writes nothing", () -> {
            open("A", "1000.00"); open("B", "0.00");
            // Simulates another instance committing the same key between our check and our insert.
            Transfer winner = new Transfer("winner-id", "race", "A", "B", idr("100.00"), Clock.systemUTC().instant());
            TransferRepository racing = new InMemoryTransferRepository() {
                private boolean raced;
                @Override public java.util.Optional<Transfer> findByIdempotencyKey(String key) {
                    return raced ? java.util.Optional.of(winner) : java.util.Optional.empty();
                }
                @Override public boolean insertIfAbsent(Transfer t) {
                    raced = true;
                    return false;
                }
            };
            TransferService svc = new TransferService(accounts, racing, ledger, Clock.systemUTC());
            eq("winner-id", svc.transfer(cmd("race", "A", "B", "100.00")).id(), "winner is returned");
            eq(0, ledger.findAll().size(), "loser writes no ledger entries");
        });

        tests.put("lost idempotency race with a different payload is a conflict", () -> {
            open("A", "1000.00"); open("B", "0.00");
            Transfer winner = new Transfer("winner-id", "race", "A", "B", idr("100.00"), Clock.systemUTC().instant());
            TransferRepository racing = new InMemoryTransferRepository() {
                private boolean raced;
                @Override public java.util.Optional<Transfer> findByIdempotencyKey(String key) {
                    return raced ? java.util.Optional.of(winner) : java.util.Optional.empty();
                }
                @Override public boolean insertIfAbsent(Transfer t) {
                    raced = true;
                    return false;
                }
            };
            TransferService svc = new TransferService(accounts, racing, ledger, Clock.systemUTC());
            throwsA(IdempotencyConflictException.class,
                    () -> svc.transfer(cmd("race", "A", "B", "200.00")), "different amount");
            eq(0, ledger.findAll().size(), "no ledger entries");
        });

        tests.put("key committed by another instance while we waited for the locks is replayed, not re-executed", () -> {
            // The winner already drained the sender, so re-running our copy would fail with insufficient funds.
            // The correct answer is the winner's transfer.
            open("A", "50.00"); open("B", "100.00");
            Transfer winner = new Transfer("winner-id", "late", "A", "B", idr("100.00"), Clock.systemUTC().instant());
            TransferRepository late = new InMemoryTransferRepository() {
                private int lookups;
                @Override public java.util.Optional<Transfer> findByIdempotencyKey(String key) {
                    return lookups++ == 0 ? java.util.Optional.empty() : java.util.Optional.of(winner);
                }
                @Override public boolean insertIfAbsent(Transfer t) {
                    throw new AssertionError("must not try to insert once the winner is visible");
                }
            };
            TransferService svc = new TransferService(accounts, late, ledger, Clock.systemUTC());
            eq("winner-id", svc.transfer(cmd("late", "A", "B", "100.00")).id(), "winner is returned");
            eq(0, ledger.findAll().size(), "no ledger entries written");
        });

        int failed = 0;
        for (var entry : tests.entrySet()) {
            setUp();
            try {
                entry.getValue().run();
                System.out.println("PASS  " + entry.getKey());
            } catch (Throwable t) {
                failed++;
                System.out.println("FAIL  " + entry.getKey() + "  ->  " + t);
            }
        }
        System.out.println("\n" + (tests.size() - failed) + "/" + tests.size() + " passed");
        return failed;
    }
}
