<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/logo-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="assets/logo-light.svg">
    <img src="assets/logo-light.svg" alt="Neraca" width="440">
  </picture>
</p>

**Neraca** (Indonesian for "balance") is a double-entry ledger and money-transfer service in Java.
The core (`domain/`, `service/`, `repository/`) is plain Java with no framework; a thin Spring Boot layer exposes it as a REST API.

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
mvn test                # everything: core scenarios + REST API tests (JDK 21, Maven 3.9+)
mvn spring-boot:run     # start the API on http://localhost:8080
./run-tests.sh          # core scenarios only, needs just a JDK (no Maven, no dependencies)
```

## REST API

| Method | Path | Notes |
|---|---|---|
| `POST` | `/accounts` | `{"id","openingBalance","currency"}` → 201; existing id → 409 |
| `GET` | `/accounts/{id}` | balance |
| `GET` | `/accounts/{id}/entries` | ledger entries for the account |
| `POST` | `/transfers` | requires an `Idempotency-Key` header; `{"fromAccountId","toAccountId","amount","currency"}` |

```bash
curl -X POST localhost:8080/accounts -H "Content-Type: application/json" \
  -d '{"id":"alice","openingBalance":1000,"currency":"IDR"}'
curl -X POST localhost:8080/accounts -H "Content-Type: application/json" \
  -d '{"id":"bob","openingBalance":0,"currency":"IDR"}'

curl -X POST localhost:8080/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-1001" \
  -d '{"fromAccountId":"alice","toAccountId":"bob","amount":250,"currency":"IDR"}'
# repeat the same command: same transfer returned, money moves once
```

Errors are `application/problem+json`: 400 invalid input, 404 unknown account, 409 key reused with a different payload (or duplicate account), 422 insufficient funds.

## PostgreSQL (in progress)

The schema lives in `src/main/resources/db/migration/V1__init.sql` and is applied by Flyway. The database enforces the invariants itself: `UNIQUE(idempotency_key)`, no negative balances, one DEBIT and one CREDIT per transfer, and append-only `transfers` / `ledger_entries` (triggers reject UPDATE and DELETE).

```bash
docker compose up -d                                          # local PostgreSQL 16
mvn spring-boot:run -Dspring-boot.run.profiles=postgres       # Flyway migrates on startup
docker compose exec db psql -U neraca -c '\dt'                # inspect the tables
```

With the `postgres` profile, accounts and ledger reads are stored in PostgreSQL (`JdbcAccountRepository`, `JdbcLedgerRepository`) and survive restarts. `POST /transfers` is disabled under this profile until the JDBC transfer path (row locks in ascending account-id order, `ON CONFLICT` idempotency) lands in the next step.

Tests include concurrency scenarios: 64 threads sending transfers in opposite directions (no deadlock, total conserved), 50 threads replaying one idempotency key (executed exactly once), and 40 threads racing to overdraw one account (balance never negative).

## Structure

```
src/main/java/dev/azmcode/ledger/
  domain/       Money, Account, Transfer, LedgerEntry, exceptions
  repository/   ports (interfaces) + in-memory implementations; jdbc/ = PostgreSQL implementations
  service/      TransferService, AccountService
  web/          Spring controllers, DTOs, exception handler
  config/       bean wiring
src/test/java/  LedgerTests (dependency-free scenarios), JUnit + MockMvc API tests
```

## Known limitations (intentional for this phase)

- State is in memory only. Per-key idempotency locks are never evicted.
- Single currency per transfer; no FX.
- Failed transfers are not recorded, so retrying a failed key re-executes it.

## Roadmap

- [x] Spring Boot REST API (`POST /transfers` with an `Idempotency-Key` header)
- [ ] PostgreSQL + Flyway; `UNIQUE(idempotency_key)`; `SELECT ... FOR UPDATE` with the same lock ordering
- [ ] JUnit 5 + Testcontainers, GitHub Actions CI
