# Trading Core

Backend of the **Trading Platform**: a paper-trading stock exchange with a double-entry ledger at its core. Users place orders, an in-memory matching engine matches them, and every trade settles as balanced ledger postings for both cash and shares.

The service starts as a **modular monolith** built with Spring Modulith. Module boundaries are checked by tests, so modules can be extracted into separate services later (see [ADR 0001](../../docs/adr/0001-modular-monolith-first.md)).

<!-- TODO: add a CI status badge once .github/workflows/ci.yml exists -->

> **Status:** <!-- TODO: e.g. "Stage 1: core ledger and matching in progress" -->

---

## Tech stack

| Area | Choice |
| --- | --- |
| Language | Java 25 (Gradle toolchain) |
| Framework | Spring Boot 4.2, Spring Modulith |
| Database | PostgreSQL 17, Flyway migrations |
| Testing | JUnit 5, Testcontainers, Spring Modulith test support |
| Build | Gradle (Kotlin DSL) |
| Local infra | Docker Compose (`infra/compose.yaml`), started by Spring Boot's Docker Compose support |

<!-- TODO: add libraries as you introduce them (OpenAPI, jqwik, Kafka, ...) -->

---

## Modules

Each module is a direct sub-package of `ua.rhushpit.trading`. A module's top-level package is its public API; sub-packages such as `internal` are private to it.

| Module        | Responsibility                                           | Public API                           |
|---------------|----------------------------------------------------------|--------------------------------------|
| `accounts`    | <!-- TODO -->                                            | <!-- TODO: main service / events --> |
| `ledger`      | Double-entry postings for cash and shares; balances      | <!-- TODO -->                        |
| `instruments` | <!-- TODO -->                                            | <!-- TODO -->                        |
| `orders`      | <!-- TODO -->                                            | <!-- TODO -->                        |
| `matching`    | In-memory order book per instrument, price-time priority | <!-- TODO -->                        |

How modules talk to each other: <!-- TODO: direct calls vs application events, and why -->

---

## Getting started

### Prerequisites

- JDK 25 (`sdk env` at the repo root picks it up from `.sdkmanrc`)
- Docker (running and reachable from your shell; on WSL, Docker Desktop with WSL integration)

### Run locally

```bash
./gradlew bootRun
```

Spring Boot starts Postgres from `infra/compose.yaml` automatically and applies Flyway migrations.

<!-- TODO: say whether the database keeps running after the app stops (start-only lifecycle) and how to stop it -->

Alternative, without Compose: run `TestTradingCoreApplication` from your IDE, which starts Postgres with Testcontainers.

<!-- TODO: pick one as the main way and say so here -->

Health check: <http://localhost:8080/actuator/health>

---

## Configuration

| Variable                        | Default (local) | Description   |
|---------------------------------|-----------------|---------------|
| <!-- TODO: e.g. DB_URL -->      | <!-- TODO -->   | <!-- TODO --> |
| <!-- TODO: e.g. DB_USERNAME --> | <!-- TODO -->   | <!-- TODO --> |
| <!-- TODO: e.g. DB_PASSWORD --> | <!-- TODO -->   | <!-- TODO --> |
| `SERVER_PORT`                   | `8080`          | HTTP port     |

Local defaults are for development only. Real environments must provide their own values.

---

## Database and migrations

- Migrations live in `src/main/resources/db/migration`, named `V<number>__<description>.sql`.
- Never edit a migration that has been merged; add a new one instead.
- Amounts are stored as <!-- TODO: integer minor units or NUMERIC, and why -->.

<!-- TODO: short description of the main tables once they exist -->

---

## Testing

```bash
./gradlew test
```

| Type             | What it covers                                                       | Where         |
|------------------|----------------------------------------------------------------------|---------------|
| Unit             | Domain rules (balancing, matching)                                   | <!-- TODO --> |
| Integration      | Real Postgres via Testcontainers                                     | <!-- TODO --> |
| Module structure | `ApplicationModules.verify()`: no module touches another's internals | <!-- TODO --> |
| Property-based   | <!-- TODO: e.g. money and shares are never created or lost -->       | <!-- TODO --> |

---

## API

<!-- TODO: link to the OpenAPI / Swagger UI once added, e.g. http://localhost:8080/swagger-ui.html -->

All business endpoints live under `/api`. <!-- TODO: list the main endpoints once they exist -->

---

## Project structure

```
src/main/java/ua/rhushpit/trading/
  TradingCoreApplication.java
  accounts/
  ledger/
  instruments/
  orders/
  matching/
src/main/resources/
  application.properties
  db/migration/
src/test/java/ua/rhushpit/trading/
```

---

## Architecture decisions

Decisions are recorded in [`docs/adr`](../../docs/adr).

| ADR                                                   | Decision                    |
|-------------------------------------------------------|-----------------------------|
| [0001](../../docs/adr/0001-modular-monolith-first.md) | Start as a modular monolith |
| <!-- TODO -->                                         | <!-- TODO -->               |

---

## Roadmap

- [ ] Stage 1: modular monolith (accounts, ledger, orders, matching, settlement)
- [ ] Stage 2: real time (WebSocket, market data simulator, portfolio and P&L)
- [ ] Stage 3: security and events (Keycloak, Kafka, service extraction)
- [ ] Stage 4: performance and resilience (JMH, replay, observability)
- [ ] Stage 5: cloud (Kubernetes, Terraform, CI/CD)

## Notes
Migrations may be edited until the first deployed environment (Stage 5). After that, applied migrations are immutable.
