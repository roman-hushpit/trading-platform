# DESIGN PROPOSAL: Ledger transactions, entries and order holds
 
Status: Accepted (see ADR 0002)
Date: 2026-12-05
 
## Feature
 
Extend `ledger.accounts` with balances, and introduce transactions and entries so that every movement of cash and shares is recorded as a balanced double-entry transaction. Funds for open orders are reserved through hold accounts, so a matched trade can always settle.
 
## My approach
 
### 1. Money representation
 
- All amounts are `BIGINT` in **minor units of the asset**, using `assets.scale`: USD in cents (scale 2), AAPL in whole shares (scale 0).
- No floating-point types anywhere in the ledger.
- Prices belong to the orders domain. In Stage 1 the tick size is **$0.01** and only **whole shares** can be traded, so `quantity × price` is always an exact number of cents and **no rounding is needed anywhere**. Orders with a price that is not a multiple of the tick size are rejected by validation in the orders module.
- Fee in Stage 1: a **fixed $1 per trade, paid by the buyer only**. The hold for a BUY order is `quantity × limit_price + fee`.
 
### 2. Accounts and normal balances
 
The ledger always records the **platform's** books.
 
| Purpose  | Meaning for the platform                                           | Normal balance | Can go negative |
|----------|--------------------------------------------------------------------|----------------|-----------------|
| TREASURY | Cash / shares the platform holds (external boundary)               | DEBIT          | Yes             |
| FEES     | Fee revenue the platform earned                                    | CREDIT         | Yes             |
| USER     | Cash / shares the platform owes the user (available)               | CREDIT         | **No**          |
| HOLD     | Cash / shares the platform owes the user, reserved for open orders | CREDIT         | **No**          |
 
- One account per `(owner_id, purpose, asset_code)`.
- **Account creation:** a user's `USER` and `HOLD` accounts for **USD** are created at registration (a deposit is needed straight away). Accounts for a **security** are created lazily, when the user places their first order in it, so adding a new security to `assets` creates nothing for existing users. Creation is find-or-create; the unique key `(owner_id, purpose, asset_code)` from V1 prevents duplicates when two orders race.
- `TREASURY` acts as the boundary to the outside world (initial issuance, deposits, withdrawals, fee payouts), so restricting its balance would block valid system flows. `FEES` may go negative after refunds.
 
### 3. Balance storage
 
- One `balance` per account, stored **in the direction of its normal balance**, so a healthy balance is positive and matches what a person sees (Alice with $1,000 has `balance = 100000`).
- Posting rule, the same for every account:
  - `entry.direction == account.normal_balance` → `balance += amount`
  - otherwise → `balance -= amount`
- If one transaction has several entries on the same account, the account is updated **once** with the net delta.
- `balance` is a cache of the sum of the account's entries and is always updated in the **same database transaction** as the entries.
 
### 4. Transaction invariants (enforced in Java)
 
The `Transaction` constructor/builder fails fast if any rule is violated, so an unbalanced transaction cannot exist in memory:
 
1. At least two entries.
2. Every `amount > 0`; direction comes only from `DEBIT` / `CREDIT`, never from the sign.
3. Each entry uses the asset of its account (`account.asset_code`); an asset mismatch is rejected.
4. **Zero-sum per asset:** for each `asset_code` in the transaction, `SUM(debits) == SUM(credits)`. A trade moves USD and AAPL in one transaction, and each asset must balance on its own.
 
Several entries on the same account are allowed (for example, a trade payment and a fee from the same USD account). Each entry carries a `type` that explains it (`TRADE_PAYMENT`, `TRADE_PROCEEDS`, `FEE`, `SHARES_DELIVERY`, `HOLD`, `HOLD_RELEASE`, `DEPOSIT`).
 
**Where it is guaranteed:** in Java only. Anything that writes to these tables bypassing the ledger module could break the balance rule. Accepted for Stage 1: the ledger module is the only writer, and Spring Modulith verification prevents other modules from reaching its internals. The database adds a safety net for the most dangerous failure: `CHECK (balance >= 0)` for `USER` and `HOLD` accounts.
 
### 5. Idempotency
 
- Every transaction has a `reference` (unique, not null), e.g. `trade:<tradeId>`, `order:<orderId>:hold`, `deposit:<requestId>`, and a `type` (`DEPOSIT`, `ORDER_HOLD`, `TRADE`, `HOLD_RELEASE`).
- A repeated command with the same `reference` and **the same content** creates nothing and returns the existing transaction (at-least-once delivery is normal, especially with Kafka in Stage 3).
- The same `reference` with **different content** is a bug and is rejected with an exception.
- Two concurrent posts with the same reference: the unique constraint makes the second insert fail; it is treated as a replay.
 
### 6. Concurrency
 
- Optimistic locking with JPA `@Version` on `accounts`. All accounts are versioned, because a JPA entity writes the absolute balance value.
- Transactions and entries are insert-only rows that nobody else writes, so they need no version.
- On `OptimisticLockException` the whole posting is retried in a **new** database transaction (re-read accounts, re-check funds), up to **3 attempts**. The retry wraps the `@Transactional` method, not the other way round.
 
### 7. Order holds
 
Funds are reserved when an order is placed, so the funds are guaranteed to exist when the trade settles.
 
Example: Bob sells 10 AAPL, Alice buys 10 AAPL at limit $150, fee $1, the trade executes at $148.
 
| Step                    | Transaction (reference)             | Entries                                                                                                                                                                    |
|-------------------------|-------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Bob places SELL         | `ORDER_HOLD` (`order:B1:hold`)      | DEBIT Bob AAPL 10 · CREDIT Bob HOLD AAPL 10                                                                                                                                |
| Alice places BUY        | `ORDER_HOLD` (`order:A1:hold`)      | DEBIT Alice USD 150100 · CREDIT Alice HOLD USD 150100                                                                                                                      |
| Trade settles           | `TRADE` (`trade:T1`)                | DEBIT Alice HOLD USD 148000 (TRADE_PAYMENT) · DEBIT Alice HOLD USD 100 (FEE) · CREDIT Bob USD 148000 · CREDIT FEES USD 100 · DEBIT Bob HOLD AAPL 10 · CREDIT Alice AAPL 10 |
| Alice's order completes | `HOLD_RELEASE` (`order:A1:release`) | DEBIT Alice HOLD USD 2000 · CREDIT Alice USD 2000                                                                                                                          |
 
- Because `USER` balances cannot go negative, "insufficient funds" now happens at order placement, where it can be rejected cleanly, instead of after a match.
- Orders can fill partially. The remaining hold is released only when the order is complete (`FILLED` or `CANCELLED`), not after each partial fill.
- No pending/posted states are needed: a transaction either posts or it does not. Holds cover the "reserved" case.
 
### 8. Tables (V3 migration; V1 and V2 are not edited)
 
**`ledger.accounts`** (changes)
- add `balance BIGINT NOT NULL DEFAULT 0`
- add `version BIGINT NOT NULL DEFAULT 0`
- extend the `purpose` check with `HOLD`
- add check: `purpose NOT IN ('USER', 'HOLD') OR balance >= 0`
 
**`ledger.transactions`**
- `id UUID` primary key
- `reference` varchar, `NOT NULL`, unique
- `type` varchar with check (`DEPOSIT`, `ORDER_HOLD`, `TRADE`, `HOLD_RELEASE`)
- `created_at TIMESTAMPTZ NOT NULL`
 
**`ledger.entries`**
- `id UUID` primary key
- `transaction_id` → `transactions.id`, `NOT NULL`
- `account_id` → `accounts.id`, `NOT NULL`
- `direction` varchar with check (`DEBIT`, `CREDIT`)
- `amount BIGINT NOT NULL CHECK (amount > 0)`
- `type` varchar with check (entry types above)
- `created_at TIMESTAMPTZ NOT NULL`
- index on `account_id` (account history), index on `transaction_id`
 
### 9. Ledger module API (Java, public)
 
```
PostingResult post(PostTransactionCommand command)
```
 
- **Input:** `reference`, transaction `type`, and a list of lines (`accountId`, `direction`, `amount`, entry `type`).
- **Output:** sealed `PostingResult`:
  - `Posted(transactionId, replayed)`, where `replayed = true` when the reference already existed
  - `Rejected(INSUFFICIENT_FUNDS, accountId)`: an expected business outcome the caller must handle
- **Exceptions** (bugs and infrastructure failures, never expected in normal flow):
  - `UnbalancedTransactionException` and other invariant violations
  - `AccountNotFoundException`
  - `IdempotencyConflictException` (same reference, different content)
  - `ConcurrencyRetryExhaustedException` (version conflicts after 3 attempts)
 
Callers in Stage 1: the order placement flow (holds and releases), the `TradeExecuted` event handler (settlement), and a test/dev deposit endpoint.
 
## Alternatives I rejected and why
 
- **Pessimistic locking (`SELECT … FOR UPDATE`).** Plain reads are not blocked in Postgres either way (MVCC), so reading balances for the UI is not the trade-off. The real difference: with pessimistic locking concurrent **writers wait in a queue** holding row locks; with optimistic locking they **proceed and retry on conflict**. With low contention in Stage 1, optimistic is simpler and avoids lock waits and deadlock-ordering concerns. Pessimistic becomes better when conflicts are frequent.
- **Conditional atomic update** (`balance = balance - :x WHERE balance >= :x`, no version). Check and write in one statement, no retries. Rejected for Stage 1 in favour of standard JPA entities; it is the planned option for hot system accounts (see below).
- **Deriving balances from entries on every read.** Correct by construction, but reads cost O(number of entries), and the funds check needs the balance on every posting. Rejected; instead, the invariant "balance == sum of entries" is verified by tests.
- **`NUMERIC` instead of `BIGINT`.** `NUMERIC` is also exact. `BIGINT` is chosen because it maps to Java `long`, is faster and smaller. Cost: the code must respect each asset's scale, and overflow must be kept in mind.
- **A `reserved` column instead of HOLD accounts.** Simpler, but it is a second number that changes outside the entries, so the ledger could not explain why it changed. HOLD accounts keep one balance per account and a full audit trail.
- **Checking funds synchronously in matching before a match.** The check goes stale within milliseconds (the same race), and matching would depend on the ledger. Rejected; holds solve the race.
- **One nullable id column per source (`trade_id`, `deposit_id`, …).** Breaks with every new transaction type. Rejected in favour of a single `reference`.
- **Merging all movements on one account into a single entry.** Loses the information about what the money was for (payment vs fee). Rejected.
- **Async queue for fee and treasury updates now.** Removes contention on hot accounts, but their balances temporarily lag behind. Deferred until measurements show it is needed.
 
## Known limitations and follow-ups
 
- **Hot accounts.** `FEES` and `TREASURY` are touched by every trade, so under load they will see frequent version conflicts. Accepted for Stage 1 (single instance, low volume). Revisit in Stage 4 with JMH and load-test numbers; options are the conditional atomic update for system accounts or asynchronous updates.
- **Java-only balance guarantee.** No database-level check that each transaction balances. Revisit if anything other than the ledger module ever writes to these tables.
- **Reconciliation.** A check that `balance == sum(entries)` for every account (test now, scheduled job later).
 
## What I'm unsure about
 
Nothing blocking for Stage 1. Resolved during review: fixed $1 fee paid by the buyer, $0.01 tick size with whole shares (no rounding), USD accounts at registration and security accounts on first order.
 