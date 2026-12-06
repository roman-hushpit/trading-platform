# ADR 0002: Double-Entry Ledger Model, Balance Caching, and Order Holds

* **Status:** Accepted
* **Date:** 2026-12-06

## Context

In Stage 1, the platform needs to track cash (`USD`) and securities (`AAPL`, etc.) movements across users and internal system accounts with full auditability. 

Key domain constraints and forces:
* **Scope alignment:** While ADR 0001 anticipated ADR 0002 covering the matching-to-ledger event contract, defining the core ledger accounting model first is a prerequisite. The event contract is deferred to **ADR 0003** (ADR 0001 remains immutable as Accepted).
* **Settlement guarantees:** A matched trade must never fail due to insufficient funds at settlement time. Open orders must reserve funds upfront.
* **Precision & simplicity:** Stage 1 operates with a **$0.01** tick size, whole shares only, and a flat **$1 buyer fee** per trade, eliminating fractional amounts and rounding logic.
* **Concurrent postings:** Concurrent postings to the same account (e.g. two orders from one user) must not lose updates or overdraw a balance
* **Concurrency & replay safety:** Concurrent orders and at-least-once event delivery (especially looking ahead to Kafka in Stage 3) require optimistic concurrency control and strict idempotency.

## Considered alternatives
* **Pessimistic locking (`SELECT … FOR UPDATE`).** Plain reads are not blocked in Postgres either way (MVCC), writers queue on row locks; optimistic is simpler while conflicts are rare.
* **Conditional atomic update** (`balance = balance - :x WHERE balance >= :x`, no version). Check and write in one statement, no retries.  Rejected for Stage 1 in favor of standard JPA entities;
* **Deriving balances from entries on every read.** Correct by construction, but reads cost O(number of entries), and the funds check needs the balance on every posting.
* **`NUMERIC` instead of `BIGINT`.** `BIGINT` is chosen because it maps to Java `long`, is faster and smaller.
* **A `reserved` column instead of HOLD accounts.** Simpler, but it is a second number that changes outside the entries, so the ledger could not explain why it changed. HOLD accounts keep one balance per account and a full audit trail.
* **Checking funds synchronously in matching before a match.** The check goes stale within milliseconds (the same race), and matching would depend on the ledger. Rejected.
* **One nullable id column per source (`trade_id`, `deposit_id`, …).** Breaks with every new transaction type. Rejected in favour of a single `reference`.

## Decision

We will implement an immutable, double-entry ledger inside the `ledger` module (enforced via Spring Modulith boundaries) with cached account balances and dedicated hold accounts:

1. **Minor-Unit Representation:** All monetary and asset amounts are stored as `BIGINT` in minor units defined by `assets.scale` (e.g., `USD` in cents, shares in whole units). Floating-point types are prohibited.
2. **Platform-Perspective Accounts:** Accounts are unique per `(owner_id, purpose, asset_code)` and represent the **platform's** books:
   * `TREASURY` (`DEBIT` normal): External liquidity/custody boundary; may go negative.
   * `FEES` (`CREDIT` normal): Earned fee revenue; may go negative (e.g., refunds).
   * `USER` (`CREDIT` normal): Available user funds/shares owed by the platform; **cannot go negative**.
   * `HOLD` (`CREDIT` normal): Reserved user funds/shares locked for open orders; **cannot go negative**.
   * `USER` and `HOLD` accounts for `USD` are created at registration; security accounts are created lazily on first order via find-or-create.
3. **Cached Balance & Posting Rule:** `ledger.accounts` stores a single `balance` column oriented toward `normal_balance`, updated atomically within the same DB transaction as the entries (`balance += amount` when `entry.direction == normal_balance`, else `-=`).
4. **Java Transaction Invariants:** The `Transaction` builder fails fast unless: (a) `entries.size() >= 2`, (b) every `amount > 0`, (c) `entry.asset_code == account.asset_code`, and (d) `SUM(debits) == SUM(credits)` independently for each `asset_code`. A DB `CHECK (balance >= 0)` constraint acts as a safety net for `USER` and `HOLD` accounts.
5. **Order Holds:** Placing an order moves funds/shares from `USER` to `HOLD` (`ORDER_HOLD`). Trades settle directly from `HOLD` (`TRADE`). Partial fills leave remaining funds in `HOLD`; unused holds are returned via `HOLD_RELEASE` only when an order reaches a terminal state (`FILLED` or `CANCELLED`). No `PENDING` entry states are needed.
6. **Idempotency & Concurrency:** Every transaction carries a unique `reference` (e.g., `trade:<id>`, `order:<id>:hold`). Replays with identical payloads return the existing transaction; mismatched payloads throw an exception. `accounts` use JPA `@Version` optimistic locking, with a retry loop (up to 3 attempts) wrapping the `@Transactional` service boundary. We chose optimistic locking because every posting re-checks available funds, and a version conflict simply triggers a retry with a fresh balance. With pessimistic locking, concurrent writers would wait in a queue holding row locks; plain reads are not blocked either way in PostgreSQL. With the low Stage 1 load, conflicts are rare, so retries are cheap. Pessimistic locking becomes preferable if contention grows.

## Consequences

### Positive
* **No settlement fails due to insufficient funds:** Insufficient funds are caught cleanly at order placement rather than during trade matching.
* **Fast reads & auditability:** Account balances are read in $O(1)$ without summing historical entries, while every balance change is fully backed by immutable double-entry records.
* **Race & replay resilience:** Unique constraints on `reference`, `@Version` retries, and DB-level `CHECK` constraints prevent double-spending, lost updates, and duplicate postings.

### Negative & Known Limitations
* **Hot-account contention:** System accounts (`FEES`, `TREASURY`) are updated synchronously on every trade/deposit, which may trigger `OptimisticLockException` spikes under high throughput. *Migration path:* If contention becomes a bottleneck, do some measurements for atomic update or async processing and revisit solution on stage 4.
* **Application-level balance enforcement:** Double-entry zero-sum balancing is enforced in Java rather than SQL triggers. Any external process writing directly to ledger tables could violate accounting invariants (mitigated in Stage 1 by Spring Modulith encapsulation).
* **Shared `HOLD` account per asset:** Because a user has a single `HOLD` account per `asset_code` across multiple concurrent open orders, the `orders` domain must track each order's remaining held amount to ensure `HOLD_RELEASE` only unlocks funds belonging to the completed/cancelled order.
* **No partial-fill fee refunds/adjustments:** Stage 1 assumes a flat $1 fee per executed trade; if fee structures become percentage-based or tiered later, hold calculation and release formulas will need revision.

## References
* [Design proposal](../design_proposals/design-proposal-ledger-transactions.md)