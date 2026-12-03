# 1. Start as a modular monolith

Date: 2026-12-03
Status: Accepted

## Context

We are building a simulated equity trading platform with four core domains: accounts, double-entry ledger, order management, and an in-memory matching engine. The system is being built by a solo developer over roughly five months (~8–12 hours per week), where each stage must deliver a working, demonstrable slice.

At Stage 1, domain boundaries and internal contracts—such as how order validation reserves funds and how trade executions settle into ledger postings—are still evolving. We considered three architectural approaches:
1. **Microservices from day one:** Separate deployables, databases, and a Kafka broker immediately.
2. **Classic unstructured monolith:** A single Spring Boot application with shared models and unrestricted cross-package calls.
3. **Modular monolith:** A single deployable with strict, programmatically enforced module boundaries.

Starting with microservices introduces heavy upfront operational overhead (distributed transactions, network latency, schema versioning, multi-service CI/CD, and debugging across processes) before the domain model is proven—risking stalled delivery on a tight solo timeline. Conversely, an unstructured monolith moves fast initially but creates tangled dependencies that make our planned Stage 3 extraction into independent services (`order-service`, `matching-engine`, `ledger-service`) prohibitively expensive.

## Decision

We will build Stages 1 and 2 as a **modular monolith** inside a single Spring Boot application, organizing each domain (`accounts`, `orders`, `matching`, `ledger`) as a top-level sub-package under `ua.rhushpit.trading`.

We will use **Spring Modulith** to enforce package encapsulation and verify module boundaries automatically in our test suite so the build fails on illegal cross-module dependencies. Modules will communicate strictly through explicit public APIs or Spring application events; specifically, the matching engine will publish trade execution events rather than calling the ledger directly (the exact event contract will be detailed in a follow-up ADR).

We will extract `matching-engine`, `order-service`, and `ledger-service` into standalone services in **Stage 3**, triggered once the core trading flow is stable and we introduce Kafka for durable event streaming and independent scaling of the low-latency matching path.

## Consequences

### Positive
* **High early velocity:** Single build, single deployment artifact, and straightforward local debugging let us deliver a working end-to-end trading flow in Stage 1.
* **Safe refactoring:** Changing domain boundaries or event payloads while the model settles requires only a compiler check rather than coordinated multi-repo deployments.
* **Pragmatic consistency:** Where strictly needed during early stages, operations can rely on local database transactions while we formalize asynchronous saga/event flows.
* **Extraction readiness:** Spring Modulith's boundary verification prevents hidden coupling, keeping the Stage 3 split mechanical rather than architectural.

### Negative
* **Shared runtime and failure domain:** A memory spike or crash in one module (such as the in-memory order book) affects the entire application, and modules cannot scale independently until Stage 3.
* **Shared database temptation:** All modules share one PostgreSQL instance, creating a constant risk of shortcutting boundaries via cross-module SQL joins or foreign keys.
* **Deferred migration cost:** Splitting out services in Stage 3 will still require separating database schemas/instances and replacing in-process Spring events with Kafka producers and consumers.

### Follow-ups
* **Database isolation rules:** Every module owns its own tables (separate schemas, e.g., `ledger.*`, `orders.*`); cross-module foreign keys, shared entities, and cross-module SQL joins are forbidden.
* **Event-first communication:** Model `orders -> matching` and `matching -> ledger` interactions via domain events from Stage 1 so replacing Spring's event bus with Kafka in Stage 3 requires minimal business-logic changes.
* **Next ADRs:** Write `0002` covering the matching-to-ledger event contract and double-entry settlement guarantees, and `0003` in Stage 3 when extracting the services onto Kafka.