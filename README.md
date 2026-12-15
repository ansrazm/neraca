<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/logo-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="assets/logo-light.svg">
    <img src="assets/logo-light.svg" alt="Neraca" width="440">
  </picture>
</p>

<p align="center">
  <a href="https://github.com/ansrazm/neraca/actions/workflows/ci.yml"><img src="https://github.com/ansrazm/neraca/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <img src="https://img.shields.io/badge/Java-21-orange" alt="Java 21">
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F" alt="Spring Boot 3.5">
  <img src="https://img.shields.io/badge/PostgreSQL-16-336791" alt="PostgreSQL 16">
</p>

**Neraca** (Indonesian for "balance") is a double-entry ledger and money-transfer service in Java.
The core (`domain/`, `service/`, `repository/`) is plain Java with no framework; a thin Spring Boot layer exposes it as a REST API.

## Quick start

Only Docker is needed (no JDK or Maven on the host):

```bash
docker compose up --build     # API + PostgreSQL 16
```

Open <http://localhost:8080>. It redirects to the **Swagger UI**, where every endpoint can be tried in the browser. The OpenAPI document is at `/v3/api-docs`.

To see idempotency at work: create two accounts, then send `POST /transfers` twice with the same `Idempotency-Key`. The second call returns the original transfer and the balance changes only once.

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

Interactive docs: Swagger UI at `/swagger-ui.html` (the server root redirects there), OpenAPI JSON at `/v3/api-docs`.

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

## PostgreSQL

The schema lives in `src/main/resources/db/migration/V1__init.sql` and is applied by Flyway. The database enforces the invariants itself: `UNIQUE(idempotency_key)`, no negative balances, one DEBIT and one CREDIT per transfer, and append-only `transfers` / `ledger_entries` (triggers reject UPDATE and DELETE).

```bash
docker compose up -d db                                       # local PostgreSQL 16 only
mvn spring-boot:run -Dspring-boot.run.profiles=postgres       # Flyway migrates on startup
docker compose exec db psql -U neraca -c '\dt'                # inspect the tables
```

With the `postgres` profile, accounts, transfers and the ledger are stored in PostgreSQL (`JdbcAccountRepository`, `JdbcTransferRepository`, `JdbcLedgerRepository`) and survive restarts. Each `POST /transfers` runs in one database transaction:

- Both account rows are locked with `SELECT ... FOR UPDATE` in ascending account-id order, so opposite transfers cannot deadlock.
- The transfer row is inserted with `ON CONFLICT (idempotency_key) DO NOTHING`. Whoever loses a race on the same key returns the winner's transfer (or 409 if the payload differs) and writes nothing.
- Any error rolls back balances, transfer and ledger entries together.

Tests include concurrency scenarios: 64 threads sending transfers in opposite directions (no deadlock, total conserved), 50 threads replaying one idempotency key (executed exactly once), and 40 threads racing to overdraw one account (balance never negative).

### Integration tests against a real PostgreSQL

`PostgresIntegrationTest` starts a throwaway `postgres:16-alpine` container with Testcontainers, applies the Flyway migration and drives `TransferService` through the JDBC repositories: rollback of failed transfers, one execution per idempotency key under 30 threads, and opposite transfers without deadlock. It is skipped automatically when Docker is not available, so `mvn test` still works without it. GitHub Actions (`.github/workflows/ci.yml`) runs `mvn verify` with Docker on every push and pull request.

## Structure

```
src/main/java/dev/azmcode/ledger/
  domain/       Money, Account, Transfer, LedgerEntry, exceptions
  repository/   ports (interfaces) + in-memory implementations; jdbc/ = PostgreSQL implementations
  service/      TransferService, AccountService
  web/          Spring controllers, DTOs, exception handler
  config/       bean wiring
Dockerfile, docker-compose.yml, scripts/smoke-test.sh   container build and end-to-end smoke test
src/test/java/  LedgerTests (dependency-free scenarios), JUnit + MockMvc API tests
```

## Known limitations (intentional for this phase)

- The default profile keeps state in memory only; use the `postgres` profile for persistence. The in-process per-key lock is striped (256 monitors), so memory stays bounded; the database constraint, not that lock, guarantees idempotency.
- Single currency per transfer; no FX.
- Failed transfers are not recorded, so retrying a failed key re-executes it.

## Roadmap

- [x] Spring Boot REST API (`POST /transfers` with an `Idempotency-Key` header)
- [x] PostgreSQL + Flyway; `UNIQUE(idempotency_key)`; `SELECT ... FOR UPDATE` with the same lock ordering
- [x] JUnit 5 + Testcontainers (`PostgresIntegrationTest`), GitHub Actions CI
- [x] OpenAPI / Swagger UI (springdoc)
- [x] Multi-stage Dockerfile and `docker compose up --build`; CI builds the image and runs `scripts/smoke-test.sh` against it
