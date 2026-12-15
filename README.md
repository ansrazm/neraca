<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/logo-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="assets/logo-light.svg">
    <img src="assets/logo-light.svg" alt="Neraca" width="440">
  </picture>
</p>

**Neraca** (Indonesian for "balance") is a double-entry ledger and money-transfer core in plain Java 17+, with no framework and no dependencies.
Phase 1 of a banking-style service: the part that has to be correct before any REST or database layer is added.

## What it guarantees

| Concern | How it is handled |
|---|---|
| Money precision | `Money` uses `BigDecimal`, normalised to 2 decimals; sub-cent input is rejected, never rounded |
| Atomic transfer | Funds are checked before any balance changes; a failed transfer leaves no ledger entries and no transfer record |
| Double entry | Each transfer appends exactly one `DEBIT` and one `CREDIT` of equal amount; `sum(debit) == sum(credit)` is asserted in tests |
| Idempotency | Same key + same payload returns the original transfer; same key + different payload is rejected (`IdempotencyConflictException`) |
| Deadlock freedom | Both account locks are always taken in ascending account-id order, so A→B and B→A cannot deadlock |
| Audit trail | `LedgerRepository` is append-only: it has no update or delete method |

## Run

```bash
./run-tests.sh        # needs only a JDK 17+ (developed on JDK 21)
```

Tests include concurrency scenarios: 64 threads sending transfers in opposite directions (no deadlock, total conserved), 50 threads replaying one idempotency key (executed exactly once), and 40 threads racing to overdraw one account (balance never negative).

## Structure

```
src/main/java/dev/azmcode/ledger/
  domain/       Money, Account, Transfer, LedgerEntry, exceptions
  repository/   ports (interfaces) + in-memory implementations
  service/      TransferService
src/test/java/  LedgerTests (dependency-free runner)
```

## Known limitations (intentional for this phase)

- State is in memory only. Per-key idempotency locks are never evicted.
- Single currency per transfer; no FX.
- Failed transfers are not recorded, so retrying a failed key re-executes it.

## Roadmap

- [ ] Spring Boot REST API (`POST /transfers` with an `Idempotency-Key` header)
- [ ] PostgreSQL + Flyway; `UNIQUE(idempotency_key)`; `SELECT ... FOR UPDATE` with the same lock ordering
- [ ] JUnit 5 + Testcontainers, GitHub Actions CI
