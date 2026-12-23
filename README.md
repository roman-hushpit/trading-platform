# Trading Platform

[![Build & Test](https://github.com/roman-hushpit/trading-platform/actions/workflows/ci.yaml/badge.svg?branch=develop)](https://github.com/roman-hushpit/trading-platform/actions/workflows/ci.yaml)

A simulated equity trading platform with a double-entry ledger at its core. Users place limit and market orders, an in-memory matching engine executes trades, and every trade settles as balanced ledger postings for cash and shares. Money is simulated; there is no real broker integration.

The project starts as a modular monolith (Spring Modulith) and is planned to split into services around Kafka once the core trading flow is stable. See [ADR 0001](docs/adr/0001-modular-monolith-first.md).

> **Status:** Week 1 (project setup) is done: build, CI, database schema for the ledger, and a UI that shows backend health. Stage 1 (accounts, orders, matching, settlement) is in progress.

<!-- TODO: add a screenshot or short GIF once the first trading screen exists -->

---

## Repository layout

```
trading-platform/
  backend/trading-core/   Spring Boot 4 app (Java 25), Spring Modulith modules, Flyway migrations
  frontend/trading-ui/    React 19 + TypeScript (Vite)
  infra/compose.yaml      Local infrastructure: Postgres (Kafka and Keycloak come later)
  docs/adr/               Architecture decision records
  .github/workflows/      CI: backend build and tests, frontend lint, typecheck, tests and build
```

Each part has its own README with details:
[backend](backend/trading-core/README.md) · [frontend](frontend/trading-ui/README.md)

## Tech stack

| Area     | Choice                                                                    |
| -------- | ------------------------------------------------------------------------- |
| Backend  | Java 25, Spring Boot 4, Spring Modulith, Spring Data JPA, Flyway          |
| Database | PostgreSQL 17                                                             |
| Frontend | React 19, TypeScript (strict), Vite                                       |
| Testing  | JUnit 5, Testcontainers, RestTestClient, Vitest, React Testing Library    |
| Quality  | Spotless (Palantir), Checkstyle, ESLint, Prettier                         |
| CI       | GitHub Actions, required checks on `develop` and `main`                   |

---

## Run locally

### Prerequisites

| Tool   | Version             | Notes                                                               |
|--------|---------------------|---------------------------------------------------------------------|
| JDK    | 25                  | `sdk env install` picks the version from `.sdkmanrc`                |
| Node   | see `.nvmrc`        | `nvm install` inside `frontend/trading-ui`                          |
| Docker | with Docker Compose | Docker Desktop on Windows/macOS (enable WSL integration on Windows) |

On Windows, clone and run everything **inside WSL**, not on the Windows file system.

### 1. Clone

```bash
git clone https://github.com/roman-hushpit/trading-platform.git
cd trading-platform
sdk env install
```

### 2. Start the backend

```bash
cd backend/trading-core
./gradlew bootRun
```

The backend starts Postgres from `infra/compose.yaml` automatically (Spring Boot Docker Compose support) and runs all Flyway migrations on startup. It listens on <http://localhost:8080>.

Check it: <http://localhost:8080/actuator/health> should return `{"status":"UP"}`.

To start the database on its own instead:

```bash
docker compose -f infra/compose.yaml up -d
```

### 3. Start the frontend

In a second terminal:

```bash
cd frontend/trading-ui
nvm install
npm ci
npm run dev
```

Open <http://localhost:5173>. The page shows **Backend status: UP**. Vite proxies `/api` and `/actuator` to the backend, so no URLs are hardcoded in the UI.

### Stop and reset

```bash
docker compose -f infra/compose.yaml down      # stop Postgres, keep data
docker compose -f infra/compose.yaml down -v   # stop and delete all local data
```

---

## Tests and checks

These are the same checks CI runs on every pull request.

```bash
# Backend: unit, integration (Testcontainers), Modulith boundaries, Spotless, Checkstyle
cd backend/trading-core
./gradlew check
./gradlew spotlessApply      # fix formatting

# Frontend
cd frontend/trading-ui
npm run format:check         # npm run format to fix
npm run lint
npm run typecheck
npm run test
npm run build
```

Integration tests start their own Postgres container, so Docker must be running.

---

## Architecture decisions

Significant decisions are recorded as ADRs in [`docs/adr`](docs/adr/README.md).

| ADR                                                   | Decision                                                    | Status   |
|-------------------------------------------------------|-------------------------------------------------------------|----------|
| [0001](docs/adr/0001-modular-monolith-first.md)       | Start as a modular monolith                                 | Accepted |
| [0002](docs/adr/0002-ledger-model-and-order-holds.md) | Double-Entry Ledger Model, Balance Caching, and Order Holds | Accepted | 
| [0003](docs/adr/0003-order-matching-ledger-contract.md) | Order placement, matching and ledger contract | Accepted | 

## Roadmap

- [x] Week 1: project setup, CI, ledger schema, health check UI
- [ ] Stage 1: modular monolith end to end (accounts, ledger, orders, matching, settlement)
- [ ] Stage 2: real time (WebSocket, market data simulator, portfolio and P&L)
- [ ] Stage 3: security and events (Keycloak, Kafka, service extraction)
- [ ] Stage 4: performance and resilience (JMH, replay, observability)
- [ ] Stage 5: cloud (Kubernetes, Terraform, CI/CD)

## Contributing workflow

- Branch from the latest `develop`; never commit to `develop` or `main` directly.
- One logical change per pull request; CI must be green before merge.
- Pull requests are squash-merged, so the PR title becomes the commit message.