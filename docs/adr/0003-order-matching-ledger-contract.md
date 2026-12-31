# ADR 0003: Order placement, matching and ledger contract

- **Status:** Accepted
- **Date:** 2026-12-12 (revised 2026-12-17: order book moved to `matching`; revised 2026-12-18: `matching` isolated, settlement and fees in `orders`, synchronous events incl. `OrderRestedEvent`; revised 2026-12-23: worker loop, executor, failure policy, retry profiles, event registry; settlement idempotency via `order_fills`, settlement invariants, account lock order; revised 2026-12-28: `order_fills` surrogate key, trade id only in `TradeExecutedEvent`, `reference` in settlement errors; revised 2026-12-29: `204` for an already cancelled order, `404` for an order of another user, advisory lock in cancellation)
- **Deciders:** Roman Hushpit
- **Related:** [ADR 0002 — Ledger model and order holds](0002-ledger-model-and-order-holds.md) (amended by §13)

## Context

The ledger module can post balanced, idempotent transactions with optimistic locking. We now need the flow that turns a user's order into ledger postings:

```
            enqueue PLACE / CANCEL
  orders ─────────────────────────►  matching (queue, book, trades)
    │  ▲                                   │
    │  └──── TradeExecutedEvent ───────────┘   synchronous, same transaction
    │        OrderRestedEvent
    │        OrderCancelledEvent
    ▼
  ledger   ORDER_HOLD, TRADE, HOLD_RELEASE — all posted by orders
```

Forces:

- **Money safety first.** A user must never commit more funds or shares than they own, even under concurrency or partial failure.
- **Correct priority.** Orders must execute in price-time priority.
- **Crash safety.** A process killed at any moment must leave the system consistent and able to resume.
- **Room to grow.** Stage 1 runs as one instance on one Postgres. The design must have a clear path to several instances, an in-memory book and a message broker without changing the domain model.

## Decision

### 1. Matching model: Continuous Limit Order Book (CLOB)

We use a CLOB with price-time priority. It is simpler than batch auctions and is what users expect from a trading platform.

Frequent Batch Auctions (FBA) may be added later as a separate mode, for example for market open. To keep that possible, there is one invariant:

> The `orders` module never assumes that matching happens immediately after acceptance.

We do **not** introduce a `MatchingStrategy` abstraction now (YAGNI). The boundary is the command contract (§6), not an interface.

### 2. Order types and time in force

| Type          | Stage 1       | Behaviour                                                                          |
|---------------|---------------|------------------------------------------------------------------------------------|
| Limit **GTC** | Yes           | Rests in the book until filled or cancelled                                        |
| Limit **IOC** | Yes           | Fills what crosses now; the rest is cancelled and released in the same transaction |
| **Market**    | No (deferred) | See below                                                                          |

IOC needs no new mechanism: it is an order that never enters the book.

Market orders are deferred because of the hold. A market BUY has no limit price, so the platform cannot calculate how much to hold. The usual answers are a protection limit (market order = limit order at best ask + X%) or a client-supplied maximum notional. Both are a separate decision.

### 3. Module and data ownership

Each module owns its schema. **No foreign keys are created between schemas of different modules**; integrity across modules is enforced by application code. Cross-schema FKs would bypass module boundaries at the database level and block moving a module into its own service (ADR 0001).

| Module     | Owns                                                                     | Meaning                                                                                              |
|------------|--------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------|
| `orders`   | `orders.orders`, `orders.order_fills`                                    | Order **lifecycle** as the client sees it: request, status, filled quantity, money held and consumed |
| `matching` | `matching.matching_commands`, `matching.book_entries`, `matching.trades` | Engine **working state** and execution facts                                                         |
| `ledger`   | `ledger.*`                                                               | Money and shares (ADR 0002)                                                                          |

**Dependencies point one way: `orders → matching` and `orders → ledger`. `matching` depends on no other module.** `matching` never calls `orders`; it publishes events that `orders` listens to (§16). Without this, `orders` (enqueues commands) and `matching` (if it called `orders` with executions) would depend on each other, and Spring Modulith's verification fails on cycles.

**Shared kernel.** Types used by more than one module live in the open `shared` module and stay minimal: `Side`, `TimeInForce`, `PlatformUser`, plus infrastructure (`BaseEntity`, retry). Types used by one module stay in it: `OrderStatus` and `OrderType` belong to `orders`; `Direction` belongs to `ledger`.

**The order book belongs to `matching`, not to `orders`.** An order (lifecycle, kept forever for history and audit) and a book entry (engine state, exists only while the order can trade) are different things. Real exchanges split them the same way: an order management system and a matching engine that reports executions back.

| Question                                            | Book in `orders` (rejected)                            | Book in `matching` (chosen)                                            |
|-----------------------------------------------------|--------------------------------------------------------|------------------------------------------------------------------------|
| Who needs `book_sequence`?                          | Stored in `orders`, though only the engine uses it     | Lives with the engine                                                  |
| Who decides order status?                           | Engine writes another module's table                   | `orders` derives it from reported executions                           |
| Who owns held / consumed money?                     | Mixed                                                  | `orders`                                                               |
| Moving the book in-memory, then behind Kafka        | Book must be extracted from `orders`                   | Already in place; `orders` unchanged                                   |
| Data duplicated?                                    | No                                                     | Immutable request data (safe) and remaining quantity (reconciled, §15) |
| Client consistency if modules later talk via events | Simpler, but only while everything shares one database | Eventual consistency between trade and order status                    |

The advantage of keeping the book in `orders` is temporary: it disappears as soon as the book moves out of the database. The arguments for `matching` are long-term.

**`matching` is a pure engine: it matches and records trades but never moves money.** All ledger postings are made by `orders`, which acts as the settlement side. Real exchanges split it the same way: the matching engine produces executions; clearing and settlement move money.

| Posting        | Trigger                        | Posted by |
|----------------|--------------------------------|-----------|
| `ORDER_HOLD`   | Order accepted                 | `orders`  |
| `TRADE`        | `TradeExecutedEvent`           | `orders`  |
| `HOLD_RELEASE` | Order reached a terminal state | `orders`  |

`orders` now holds two responsibilities: order lifecycle and settlement. When settlement grows (fee schedules, corporate actions, reconciliation jobs), it moves into its own `settlement` module listening to the same events.

### 4. Synchronous boundary: `POST /orders`

All REST endpoints live under `/api` (for example `POST /api/orders`); this ADR omits the prefix.

A single database transaction, wrapped in the shared retry (§10):

1. Validate the request (instrument, tick size, whole quantity, time in force).
2. Check client idempotency (§5).
3. Generate `orderId` (UUID v7) in application code.
4. Find-or-create the user's accounts the order needs through the ledger's `AccountService.getOrCreateUserAccount(userId, asset, purpose)`. Security accounts are created lazily (ADR 0002); a BUY needs the buyer's `USER` account for the security to exist before any trade.
5. Post `ORDER_HOLD` through `ledger.postInCurrentTransaction()` with reference `order:{orderId}:hold`. The amount follows §13.
6. Persist the order:
   - ledger returned `Posted` → status `ACCEPTED`, `held_amount` set;
   - ledger returned `Rejected` → status `REJECTED` (kept for audit; nothing else happens).
7. For an accepted order, call `MatchingService.enqueuePlace(PlaceOrderCommand)`. It joins the caller's transaction, inserts the command and publishes `MatchingCommandQueued(symbol)`.
8. Commit and return the order to the client.

`Rejected` is a value, not an exception, so a rejected order is committed rather than rolled back. An exception from a module called inside the transaction marks the whole transaction rollback-only, so outcomes the caller must continue after are always values.

### 5. Client idempotency

- `clientOrderId` (`VARCHAR(64)`) is supplied by the API client. It is unique per user: `UNIQUE (user_id, client_order_id)`.
- `orderId` is generated by the server and is the primary key. Client-supplied ids are never used as primary keys, because different users could send the same value.
- Same `(userId, clientOrderId)` with the **same** content → return the existing order (`200`); create nothing new.
- Same `(userId, clientOrderId)` with **different** content → `409 Conflict`; nothing is persisted for the second request. This mirrors `IdempotencyConflictException` in the ledger.
- A `409` is a protocol error, not a business rejection, so no `REJECTED` order is created for it.

### 6. Matching queue: commands in the database

The database is the queue. The event is only a wake-up signal.

`matching.matching_commands`:

| Column                                                       | Meaning                                                        |
|--------------------------------------------------------------|----------------------------------------------------------------|
| `sequence`                                                   | `BIGINT` identity, primary key. Pick-up order                  |
| `symbol`, `type` (`PLACE` / `CANCEL`), `order_id`, `user_id` | Always present                                                 |
| `side`, `limit_price`, `quantity`, `time_in_force`           | Present for `PLACE`, `NULL` for `CANCEL` (enforced by `CHECK`) |
| `processed_at`                                               | `NULL` = still to process                                      |

- **`PLACE` carries all order data the engine needs.** `matching` never reads `orders` while processing, so a broker between the modules later changes the transport, not the logic.
- `UNIQUE (order_id, type)`: at most one `PLACE` and one `CANCEL` per order.
- `MatchingCommandQueued(symbol)` is published through the **Spring Modulith event publication registry**, in the same transaction as the command. It only wakes the symbol's worker. It is internal to `matching` and handled by an `@ApplicationModuleListener`: the worker must wake **after** commit, otherwise it would not see the command yet. This differs on purpose from the settlement events in §16, which must run inside the worker's transaction.
- The registry table `event_publication` is created by a Flyway migration like the rest of the schema, not by Spring Modulith's schema initialization. Completed publications are deleted (`completion-mode: delete`): the registry is a delivery mechanism, not an audit record.
- Setting `processed_at` happens in the same transaction as the command's effects, so it is the **processing marker**: a re-delivered event finds nothing to do.
- On startup (`ApplicationReadyEvent`), every symbol with unprocessed commands is scheduled, so a missed event cannot leave a command stuck. This is required, not optional: the registry marks the wake-up event completed as soon as the listener has handed the symbol to the executor, not after the command is processed. A crash in between is covered only by this startup scan.
- **`sequence` only defines the order in which the worker picks up visible commands.** Values are assigned at INSERT but become visible at COMMIT, so command N+1 can become visible before command N. The worker therefore always selects `processed_at IS NULL ORDER BY sequence` (partial index `idx_matching_commands_pending`) and never keeps a high-water mark ("processed up to N"): a late-committing command would be skipped forever, leaving its funds on hold.
- Placing and cancelling go through one queue per symbol, so a cancel can never race with matching of the same order.

**Why commands and not order statuses as the queue.** An earlier draft used `ACCEPTED` orders as the queue and the status change as the processing marker. That breaks in two places: a taker that hits the fill cap (§9) would be treated as processed while it still crosses the book; and a cancel is not an order, so it has no place in the order of processing.

**Retention.** Processed commands are not an audit record; orders, trades and ledger postings are. Processed commands may be deleted or archived after a configurable retention period (e.g. 7 days).

**Extensibility.** Future command types (for example `MODIFY`) are new values of `type`. Their matching semantics (e.g. whether a price change loses time priority) need their own decision.

### 7. Order book: `matching.book_entries` (Stage 1: in the database)

One row = one **live** GTC order resting in the book.

| Column | Mutable | Meaning |
|---|---|---|
| `id` | no | Primary key |
| `order_id` | no | Unique; link to `orders` (no FK) |
| `user_id` | no | Owner; copied into `trades` as buyer or seller, and later used for self-trade prevention |
| `symbol`, `side`, `limit_price` | no | Copied from the `PLACE` command |
| `remaining_quantity` | **yes**, only decreases | Always `> 0` |
| `book_sequence` | no | Time priority (below) |

Lifecycle:

- **Inserted** when a `PLACE` for a GTC order leaves a remainder after matching. IOC orders never enter the book.
- **Updated** when a taker fills against it (`remaining_quantity` decreases).
- **Deleted** when `remaining_quantity` reaches zero or the order is cancelled. History lives in `orders` and `trades`, so the book stays small and its indexes need no status filter.

**Time priority.** `book_sequence` is taken from `matching.seq_book_entries_sequence` by the symbol's worker when the order enters the book. Only that single-threaded worker knows the real order in which orders entered the book. Command `sequence` and timestamps cannot be used: they are assigned at INSERT and become visible at COMMIT, so a later order could jump ahead of one already resting.

There is no version column: only the symbol's worker writes the book, so there is nothing to lock against.

**Book query.** Two partial indexes, one per side:

- SELL (asks): `(symbol, limit_price ASC, book_sequence ASC) WHERE side = 'SELL'`
- BUY (bids): `(symbol, limit_price DESC, book_sequence ASC) WHERE side = 'BUY'`

A single index cannot serve both, because bids need price descending with time ascending. For each taker the worker reads the opposite side, best price first, then `book_sequence`, limited to the fill cap (§9).

Reasoning for the database as the book in Stage 1: build a mechanism that works first, then optimize. Restart needs no recovery step.

**Trigger to revisit:** a benchmark (to be added in the plan) shows matching throughput is the bottleneck. The follow-up is an in-memory book rebuilt from `book_entries` on startup, still inside `matching`.

### 8. Single owner per instrument

At any moment, exactly one worker processes commands for a given symbol. Without this, row locks would keep data safe, but two concurrent takers would be processed in a non-deterministic order, breaking price-time priority.

| Stage                  | Mechanism                                                                                                    |
|------------------------|--------------------------------------------------------------------------------------------------------------|
| Stage 1 (one instance) | `KeyedSerialExecutor`: one virtual thread per active symbol, a per-symbol lock and a coalescing "dirty" flag |
| Several instances      | Per-symbol ownership via Postgres advisory lock (`pg_try_advisory_lock`)                                     |
| Broker                 | Kafka topic partitioned by `symbol`; the partition owner is the worker                                       |

**Stage 1 executor.** A wake-up sets the symbol's dirty flag; if it was already set, the call returns, so a burst of signals collapses into one follow-up pass. Otherwise it submits a task that takes the symbol's lock and drains while the flag can be reset (`while (dirty.getAndSet(false)) process(symbol)`). A signal that arrives during a pass is never lost: either the running loop sees the flag, or the next task waits for the lock. This replaces the earlier "fixed pool, `hash(symbol) % N`" design: there is no `N` to resize, an idle symbol costs nothing, and a busy symbol cannot delay others that happen to share its worker.

The executor guarantees single ownership only inside one JVM. Several instances need the advisory-lock row above.

### 9. Processing a command

Processing one command happens in **one database transaction**, wrapped in the worker's retry (§10). If anything fails, the whole transaction rolls back and the command stays unprocessed.

**Worker loop.** The worker processes **one command per iteration**: in a new transaction it selects the symbol's first unprocessed command (`processed_at IS NULL ORDER BY sequence LIMIT 1`), processes it and commits. It stops when no command is left. It never iterates over a list read in advance: a list snapshot would let the next command run while a capped `PLACE` (below) is still unfinished, and would miss commands committed during the pass.

The loop terminates because every iteration makes progress: it either marks a command processed, or (fill cap) records 100 trades, each of which reduces the taker's finite remaining quantity.

**`PLACE` (the order is the taker):**

1. Read the best opposite-side entries from `book_entries` that cross the taker's limit.
2. For each match:
   - execution price = the **maker's** limit price (the taker may get price improvement);
   - insert a row into `matching.trades` (below);
   - decrease the maker's `remaining_quantity`, or delete its entry when it reaches zero;
   - publish `TradeExecutedEvent` (§16); `orders` settles it in the same transaction (§12).
3. When the taker is done:
   - GTC with a remainder → insert it into `book_entries` with a new `book_sequence` and publish `OrderRestedEvent`;
   - IOC with a remainder → publish `OrderCancelledEvent` with the remaining quantity;
   - fully filled → nothing to insert.
4. Set `processed_at`.

**Fill cap: at most 100 trades per transaction.** If the taker still crosses the book after 100 fills, the transaction commits those fills but leaves the `PLACE` command **unprocessed**. It is still the first unprocessed command, so the next iteration selects it again and continues from where it stopped. No other command for the symbol runs in between, so price-time priority holds.

**Remaining quantity of the taker** is always derived as `quantity − SUM(quantity)` over the taker's rows in `matching.trades`, never taken from the command. This is what makes a continued pass after the fill cap correct, and, like `fillNo` (§11), it is derived from committed facts.

**Failure policy (poison command).** A command whose processing still fails after the worker's retries is **not skipped**: commands of one symbol must run in order, so skipping would break price-time priority or let a cancel overtake its place. Instead the worker stops the symbol loudly:

- logs an `ERROR` with the symbol, command `sequence`, type, `orderId` and `userId`, with the cause;
- increments the counter `matching.worker.failures{symbol}`;
- stops draining that symbol. The command stays first in the queue.

Other symbols are not affected. Each new wake-up for the stopped symbol tries the command again (one retry cycle and one more `ERROR` per signal); nothing retries in a loop. Unblocking needs an operator: fix the cause (data or code) and let the next signal or a restart pick the command up. This head-of-line blocking is accepted: for an exchange, a halted instrument is safer than wrong execution order.

**`CANCEL`:** if the order has a book entry, delete it and publish `OrderCancelledEvent`. If it has none (already filled), the command is a no-op. Its `PLACE` always has a lower `sequence` and is processed first, because a cancel can only be enqueued after the order exists.

**`matching.trades`** is append-only: rows are never updated or deleted. It holds `id` (UUID), `symbol`, `taker_order_id`, `fill_no`, `maker_order_id`, `taker_side`, `buyer_user_id`, `seller_user_id`, `price`, `quantity` and `created_at`. `UNIQUE (taker_order_id, fill_no)` is the database-level guard against recording the same trade twice. There is no fee column: fees are a settlement concern (§13), and the fee actually charged is recorded as the `FEE` entry of the trade's `TRADE` posting in the ledger, so history does not depend on future tariff changes.

### 10. Ledger participation and retry

**Rule: retry lives where the transaction starts.** A retry restarts the whole transaction, never a fragment of it.

| Ledger method                       | Transaction                                             | Retry | Used by                                                                                              |
|-------------------------------------|---------------------------------------------------------|-------|------------------------------------------------------------------------------------------------------|
| `post(command)`                     | Owns a new transaction; fails fast if called inside one | Yes   | Standalone flows, e.g. deposits                                                                      |
| `postInCurrentTransaction(command)` | Joins the caller's (`MANDATORY`)                        | No    | `orders`: `POST /orders` and its event listeners, which run inside the matching worker's transaction |

**Retry profiles** (`RetryProfile`; exception lists in code, counts and delays in configuration):

| Profile                | Retries on                                                               | Used by                                    |
|------------------------|--------------------------------------------------------------------------|--------------------------------------------|
| `CONCURRENCY_CONFLICT` | optimistic-lock failure, pessimistic-lock failure, integrity violation   | `POST /orders`, `ledger.post()`            |
| `MATCHING_WORKER`      | optimistic-lock failure, pessimistic-lock failure                        | The matching worker                        |

The worker does **not** retry integrity violations. In request flows they are real races (two requests with the same idempotency key). In the worker there is no concurrent writer for the symbol, so a constraint violation (for example on `UNIQUE (taker_order_id, fill_no)` or on a book entry's `order_id`) is a deterministic bug; retrying it only delays the failure policy (§9). Lock conflicts remain possible on **ledger accounts**: a user's cash account is shared by all instruments (other symbols' workers settle trades on it) and by `POST /orders` (holds). `orders` rows are not contended: both orders of a trade belong to the worker's symbol, and request flows such as cancellation only read them and enqueue a command.

- Optimistic-lock and unique-violation conflicts surface at the caller's flush/commit, so only the transaction owner can retry them.
- Callers wrap their entire use case in the shared `RetryExecutor` (`shared` module). Which exceptions are retryable is defined in code (`RetryProfile`); only counts and delays are configured.
- The `matching` module exposes command enqueueing the same way: it joins the caller's transaction and does not retry.
- The matching worker owns its transaction, so it owns the retry. A conflict raised while `orders` settles a trade inside that transaction rolls back and retries the whole command.

**Account lock order.** Account rows are locked when their `UPDATE ... WHERE version = ?` is flushed, not when they are loaded or passed to `saveAll`. Two transactions that update the same accounts in different orders can deadlock. The ledger therefore fetches the accounts in sorted order and uses hibernate order_updates to save and flush them in order as well, so every posting locks accounts in the same global order. A deadlock that still occurs (for example with a flow outside the ledger) is detected by Postgres and surfaces as a pessimistic-lock failure, which both retry profiles retry. This rule lives in `ledger` and is covered by a concurrent integration test (cycle of updating three accounts).

### 11. Ledger references

| Posting        | Reference                       | When                                                                                                                                                                                              |
|----------------|---------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `ORDER_HOLD`   | `order:{orderId}:hold`          | Order accepted (§4)                                                                                                                                                                               |
| `TRADE`        | `trade:{takerOrderId}:{fillNo}` | Each trade. `matching` assigns `fillNo = MAX(fill_no) + 1` over the taker's rows in `matching.trades`; `orders` builds the reference from `takerOrderId` and `fillNumber` in `TradeExecutedEvent` |
| `HOLD_RELEASE` | `order:{orderId}:release`       | Order reaches a terminal state with something left on hold                                                                                                                                        |

**Why `fillNo` is deterministic rather than a sequence.** A sequence would also survive ordinary retries: a rolled-back attempt leaves nothing behind. Determinism is the **second line of defence against bugs**. If a committed command were processed again (for example `processed_at` not set by mistake), the same references would be produced, the ledger would return a replay and `UNIQUE (taker_order_id, fill_no)` would reject the trade rows, so money cannot move twice. Deriving `fillNo` from `trades` works for every taker, including IOC orders and orders filled in one go that never enter the book, and continues correctly across the fill cap. No race is possible: only the symbol's worker runs this query.

All references fit in `VARCHAR(100)`.

### 12. Settlement and order lifecycle (`orders` side)

`orders` listens to `TradeExecutedEvent`, `OrderRestedEvent` and `OrderCancelledEvent` synchronously, inside the matching worker's transaction (§16). `TradeExecutedEvent` carries the trade id, so that once the modules communicate through a broker, `orders` can discard duplicate trades without a shared transaction. `OrderRestedEvent` and `OrderCancelledEvent` have no trade; each is published at most once per order, so a duplicate can be recognised by the order's status. Tolerating such duplicates is deferred until a broker is introduced; until then any event for a terminal order is an invariant violation (below).

**`orders.order_fills`** records each trade as seen by each of its two orders. It is the settlement side's own execution history and its idempotency record (idempotent consumer / inbox).

| Column        | Meaning                                                                        |
|---------------|--------------------------------------------------------------------------------|
| `id`          | Surrogate primary key (UUID), as in the other tables                           |
| `trade_id`    | From `TradeExecutedEvent`                                                      |
| `order_id`    | The buy or the sell order of the trade                                         |
| `quantity`    | Shares traded                                                                  |
| `price`       | Execution price                                                                |
| `fee`         | Fee actually charged to this order; `0` for the seller                         |
| `executed_at` | From the event                                                                 |

- `UNIQUE (trade_id, order_id)` is the idempotency key: one trade gives exactly two rows. `order_id` rather than `user_id`, because without self-trade prevention the buyer and the seller can be the same user.
- `fee` is stored, never recalculated: a later fee schedule must not change history.
- An order's `filled_quantity` is the sum of `quantity` over its rows; its `consumed_amount` is the sum of `quantity × price + fee` (BUY, USD) or of `quantity` (SELL, shares). The columns on `orders.orders` are kept for reads and reconciled against this table (§15).
- No foreign key to `orders.orders` is needed for the design, but one is allowed: both tables are in the `orders` schema.

On `TradeExecutedEvent`, `orders`:

1. Calculates the buyer's fee (fee schedule, §13). This needs only the event, so it can run before anything is written.
2. **Deduplicates.** Inserts the taker's `order_fills` row with `ON CONFLICT DO NOTHING`. If no row was inserted, the event was already settled: the listener returns without doing anything else. Both rows of a trade are written in one transaction, so one row is enough to decide. An atomic insert is used rather than "select, then insert", which would let two deliveries of the same event both pass once a broker delivers events (§16).
3. Inserts the maker's `order_fills` row.
4. Loads the buy and sell orders. Both must be live (`ACCEPTED`, `OPEN` or `PARTIALLY_FILLED`); otherwise it is an invariant violation (below).
5. Resolves the accounts of both users through `AccountService` (user `USD`/security `USER` and `HOLD` accounts; `FEES` via `getSystemAccount`).
6. Posts `TRADE` through `postInCurrentTransaction` with reference `trade:{takerOrderId}:{fillNumber}`. Example: BUY 10 @ 100, trade of 4 @ 98, fee $1:

   | Account                     | Direction | Amount |
   |-----------------------------|-----------|--------|
   | Buyer `HOLD` USD            | DEBIT     | 393    |
   | Seller `USER` USD           | CREDIT    | 392    |
   | `FEES` USD                  | CREDIT    | 1      |
   | Seller `HOLD` security      | DEBIT     | 4      |
   | Buyer `USER` security       | CREDIT    | 4      |

   The posting balances **per asset** (USD 393 = 392 + 1; shares 4 = 4). Price improvement (4 × $2) and the unused fee reserve stay on hold until the terminal state.
7. Updates both orders: `filled_quantity`, `consumed_amount` (BUY: payment plus fee; SELL: delivered shares) and status. Status is decided only by `orders`, from its own `filled_quantity` versus `quantity`; the event carries no completion flags:
   - `0 < filled_quantity < quantity` → `PARTIALLY_FILLED`;
   - `filled_quantity = quantity` → `FILLED`;
   - `filled_quantity > quantity` → invariant violation.
8. For an order that became `FILLED`, posts `HOLD_RELEASE` (below).

**Settlement invariants.** Money for a trade was reserved when the order was accepted, so settling a trade that the engine has already matched can never fail for a business reason. Any of the following is a **bug**, and the listener throws `SettlementInvariantViolationException` (with `reference`, `orderId` and the reason):

- the ledger returns `Rejected` for `TRADE` or `HOLD_RELEASE`;
- an order of the trade is not live, or an event arrives for an order in a terminal state;
- `filled_quantity` would exceed `quantity`.

The exception rolls back the worker's whole transaction (trade row, book changes, fills and postings), is not retried (§10) and triggers the failure policy (§9). The trade is never ignored and the order is never moved to a terminal state to "absorb" the error: either would commit a state in which the engine and the ledger disagree.

The same ledger result has a different meaning by context, which is why the ledger returns it as a value (§4): in `POST /orders`, `Rejected` is a business outcome (insufficient funds → `REJECTED` order); in settlement it is an invariant violation.

**Terminal states are final.** State transitions are enforced by the order model itself: a transition out of `FILLED`, `CANCELLED` or `REJECTED` throws. This guard does not rely on the ledger happening to reject a posting.

On `OrderRestedEvent`, `orders` moves the order from `ACCEPTED` to `OPEN`. An order that already has fills keeps `PARTIALLY_FILLED`.

On `OrderCancelledEvent` (user cancel or IOC remainder), `orders` sets `CANCELLED` and posts `HOLD_RELEASE`. The order must be live; an event for a terminal order is an invariant violation.

**Hold release.** Leftover hold is released **once**, when the order reaches a terminal state, by `orders` through `postInCurrentTransaction`:

- **`FILLED`**: release `held_amount − consumed_amount`. For a BUY this includes price improvement and the unused fee reserve (§13).
- **`CANCELLED`**: by the user, or the IOC remainder; release `held_amount − consumed_amount`.

A resting order keeps its hold. "No matching orders right now" is **not** a reason to release.

**Cancellation flow** (`DELETE /orders/{orderId}`):

- The caller must own the order. An unknown order and an order of another user both return `404 Not Found`, so the API does not reveal that the order exists.
- Order `REJECTED` or `FILLED` → `409 Conflict` (not cancellable); nothing is enqueued.
- Order already `CANCELLED` → `204 No Content`: the state the client asked for is already reached; nothing is enqueued.
- Otherwise enqueue a `CANCEL` command and return `202 Accepted`.
- **Cancellation is idempotent.** A repeated request returns `202` while the first `CANCEL` is pending and `204` once the order is cancelled. `matching` takes a transaction-scoped advisory lock on the order id and then checks whether a `CANCEL` exists, so concurrent requests enqueue one command and never fail with a constraint violation. A check without the lock would let two requests both pass it; `UNIQUE (order_id, type)` stays as the database-level guard.
- The final state (`CANCELLED`, or `FILLED` if matching won) becomes visible after the worker processes the command.

### 13. Fee and hold amount

ADR 0002 sets a fixed **$1 fee per trade**, paid by the buyer. With partial fills, one order can produce several trades. The fee is a settlement concern, so `orders` calculates it when it settles a trade (§12); `matching` knows nothing about fees. A fee schedule later (maker/taker rates, tiers) changes only `orders`.

**Decision: per-trade fee with a worst-case reserve.** Shares are whole, so an order produces at most `quantity` trades:

| Side | Holds                                           |
|------|-------------------------------------------------|
| BUY  | `quantity × limit_price + quantity × fee` (USD) |
| SELL | `quantity` shares                               |

Unused reserve is released at the terminal state (§12). This matches how brokers charge per execution. The cost is that large orders lock more funds than they normally use.

This amends ADR 0002, which held a single `fee` for a BUY.

### 14. Order states

```
            ┌────────── REJECTED          (hold rejected; terminal, audit only)
  request ──┤
            └── ACCEPTED ──► OPEN ──► PARTIALLY_FILLED ──► FILLED      (terminal)
                    │          │             │
                    └──────────┴─────────────┴──────────► CANCELLED   (terminal)
                    (ACCEPTED can also go straight to PARTIALLY_FILLED or FILLED)
```

- `ACCEPTED` → `OPEN` on `OrderRestedEvent`: the `PLACE` was processed and the order rests in the book without fills.
- An IOC order never reaches `OPEN`: it ends as `FILLED` or `CANCELLED` after its own `PLACE` is processed, possibly with fills.

### 15. Consistency checks

Data is duplicated across modules only where needed. **Immutable** copies (symbol, side, price, user, order request in `PLACE` and `book_entries`) cannot diverge. **Mutable** duplicates are reconciled in tests, like the ledger balances:

- Ledger: each account's balance equals the sum of its entries (ADR 0002).
- Book vs orders: for every book entry, `remaining_quantity = quantity − filled_quantity` of the order.
- Book not crossed: after any command is processed, best bid < best ask for each symbol.
- Trades vs fills: every row in `matching.trades` has exactly two rows in `orders.order_fills` (buy order and sell order) with the same `quantity` and `price`.
- Fills vs orders: an order's `filled_quantity` equals the sum of `quantity` over its `order_fills` rows, and its `consumed_amount` equals the sum derived from them (§12).
- Fees vs ledger: the sum of `fee` over `order_fills` equals the balance movement of the `FEES` account.

### 16. Inter-module events

`matching` communicates with `orders` only through events:

| Event                 | Published when                          | Main fields                                                                                                                    |
|-----------------------|-----------------------------------------|--------------------------------------------------------------------------------------------------------------------------------|
| `TradeExecutedEvent`  | Each trade                              | `tradeId`, `takerOrderId`, `fillNumber`, `symbol`, `buyOrderId`, `sellOrderId`, `takerSide`, `price`, `quantity`, `executedAt` |
| `OrderRestedEvent`    | A GTC order's remainder enters the book | `orderId`                                                                                                                      |
| `OrderCancelledEvent` | User cancel processed; IOC remainder    | `orderId`, `symbol`, `remainingQuantity`                                                                                       |

- Events are published with Spring's `ApplicationEventPublisher` and handled with a plain **`@EventListener`**: synchronously, in the publisher's transaction. An exception in a listener rolls back the worker's transaction, so trade, order update and ledger postings are atomic.
- **Not `@ApplicationModuleListener`.** That annotation runs the listener asynchronously after commit in a separate transaction, which would break the atomicity above. Changing it is an architectural decision, not a refactoring.
- Event types live in `matching.event`, exposed as a `@NamedInterface`; `orders` depends on them, never the other way round.
- Events carry facts only, never instructions or derived state such as "order completed".
- The internal wake-up event `MatchingCommandQueued` is the one exception to the synchronous rule, by design (§6): it carries no state and only triggers the worker after commit.
- A broker later changes the delivery, not the contract: the same events become messages, and the trade id lets `orders` deduplicate trades through `order_fills` (§12), which already works without a shared transaction. Atomicity is then replaced by idempotent consumers and eventual consistency between a trade and its order's status.

## Consequences

**Positive**

- Funds are reserved before an order can trade, and a hold release is a single, terminal, idempotent posting.
- A crash at any point leaves either the full result of one command (or one capped batch of fills) or nothing at all.
- Placing and cancelling go through one ordered queue per symbol, so they cannot race.
- The engine's state is fully inside `matching`, and `PLACE` carries everything it needs. `matching` depends on no other module. Moving the book in-memory or behind Kafka replaces infrastructure, not the domain model.

**Negative / accepted trade-offs**

- Matching from SQL costs several queries per taker. This is fine for Stage 1 and will be measured before optimizing.
- Remaining quantity exists in two modules and must be reconciled (§15).
- Cancellation is asynchronous (`202`); clients see the final state only after the worker processes it.
- Large BUY orders lock the worst-case fee reserve.
- `orders` carries order lifecycle, settlement and fees until a `settlement` module is split out.
- A poison command halts its whole symbol until an operator intervenes (§9). A settlement invariant violation (§12) is one such case.
- Each trade costs two extra inserts (`order_fills`) on top of the ledger posting.
- The `orders`, `matching` and `ledger` modules share one database and one transaction. Moving `ledger` into a separate service later would require a saga.

## Alternatives considered

- **Fee calculated in `matching` and stored in `matching.trades`.** Rejected (§13): the engine would need tariff knowledge it otherwise has no use for.
- **Merging `OPEN` into `ACCEPTED`.** Rejected (§14): clients could not tell an order waiting for the engine from one resting in the book.
- **`matching` posts `TRADE` and calls the `orders` API for executions.** Rejected (§3): `orders` and `matching` would depend on each other, and the engine would move money.
- **Asynchronous listeners (`@ApplicationModuleListener`) now.** Rejected for Stage 1 (§16): trade and settlement would no longer be atomic.
- **Order book in `orders.orders`.** Rejected (§3). Simpler while everything shares one database, but mixes engine state into the lifecycle table and must be undone for an in-memory book.
- **Hold in a separate transaction (`REQUIRES_NEW`) plus a saga.** Rejected for Stage 1. It requires intermediate order states and compensation, and it takes a second pool connection while the first is still held. It becomes the right design once `ledger` has its own database.
- **Trade numbers from a database sequence.** Rejected (§11): it loses the second line of defence against reprocessing bugs.
- **In-memory order book now.** Deferred until the benchmark trigger in §7 fires.
- **Polling every N seconds as the only mechanism.** Rejected as the primary mechanism, because it adds up to N seconds of latency and loads the database for nothing. Kept as the startup and recovery path (§6).
- **Synchronous cancel outside the worker.** Rejected: it would race with matching of the same order.
- **Fixed worker pool with `hash(symbol) % N`.** Replaced by the per-symbol executor (§8): no resizing problem, and symbols do not queue behind unrelated busy ones.
- **Skipping or parking a poison command (dead-letter).** Rejected for Stage 1 (§9): it breaks per-symbol ordering. Revisit together with an operator tool for inspecting and resolving halted symbols.
- **Retrying integrity violations in the worker.** Rejected (§10): in the worker they are bugs, not races.
- **Deduplicating settlement by the ledger's replay result.** Rejected (§12): it works only while the posting and the order update share one transaction, so it would break silently when `ledger` moves to its own service.
- **`order_fills` keyed by `(trade_id, user_id)`.** Rejected (§12): a self-trade gives the same key twice.
- **Absorbing a settlement failure** (ignoring the trade, or cancelling the order). Rejected (§12): it commits a state in which `matching` and the ledger disagree.
- **Frequent Batch Auctions now.** Deferred. The command contract keeps it possible (§1).
