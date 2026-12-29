# Mentoring context

Read this first at the start of every session. Update it at the end of each session.

- **Repo:** https://github.com/roman-hushpit/trading-platform (default branch `develop`)
- **Plan:** [Trading Platform Project: 5-Month Plan](https://claude.ai/artifact/LFsDMeuEfsDQ6CgHkpC1JP) — stages, gates, frontend track, ground rules (Claude Doc, private to Roman)
- **Learning resources:** [Ресурси для навчання: леджер, трейдинг, senior Java](https://claude.ai/artifact/HD1GFak8ci2mo5oCUkhSWE) — books, articles, talks, podcasts; ★ marks where to start (Claude Doc, private to Roman)
- **Decisions:** `docs/adr/` — ADR 0003 is the current contract for orders, matching, ledger and settlement
- **Backlog after Stage 5** (in the plan): market data with DataFrames (OHLCV, VWAP from `matching.trades`); post-quantum cryptography (hybrid TLS in JDK 27, ML-DSA signatures for the audit trail, crypto-agility ADR)

## How we work

- Roman designs; Claude mentors. Hint ladder starts at level 1; on design questions Claude asks and waits rather than proposing the answer.
- Roman writes domain logic, transactions, invariants, and decides **what** to test (IT scenarios).
- Claude may write on request: unit tests for existing code, test builders/helpers, mappers, DTOs, OpenAPI annotations, CI, compose, READMEs, frontend scaffolding. Roman reads Claude's code before committing.
- Reviews: short numbered list, 🔴 blocks merge, 🟡 should fix (or goes to "Open follow-ups"), ⚪ nit.
- Code marked **draft** gets structural feedback only.
- Chat in Ukrainian; code, ADRs and repo docs in English.
- Before writing code that touches existing classes, Claude reads them in the repo instead of guessing.
- One chat per PR or stage; long chats lose detail.

## Where we are

- **Stage 1** (modular monolith). Gate: two users trade one stock through the UI and balances reconcile. Target ~10 January (originally end of December).
- **Merged:** ledger (postings, holds, retry, advisory lock), `AccountService`, `POST /orders`, ADR 0003, matching worker and engine (PR #20), tradable-asset check in `POST /orders` and deterministic account lock order via `hibernate.order_updates` with `AccountLockOrderIT` (PR #21).
- **Merged:** settlement in orders (PR #22): `order_fills`, `TRADE`, order statuses, `HOLD_RELEASE`, IOC remainder, §15 reconciliation in `SettlementIT`.
- **Merged:** order lookup and cancellation end to end (PR23): `GET` and `DELETE /orders/{orderId}`, idempotent `CANCEL`.
- **Next:** UI, the last step to the Stage 1 gate.

## Open follow-ups

- [ ] Matching worker: MDC context (`symbol`, `sequence`, `orderId`).
- [ ] Matching worker: guard against an iteration without progress; one sentence in ADR 0003 §9.
- [ ] `MatchingEngineIT` ordering test: assert the second taker's `makerOrderId` (102nd maker) instead of comparing `createdAt`.
- [ ] Compare `OrderCancelledEvent.remainingQuantity` with `quantity - filled_quantity`; a mismatch is an invariant violation.
- [ ] Account lock order across several postings in one worker transaction (up to 100 trades): decide whether retry is enough.
- [ ] Later: jqwik property test "money and shares are never created or lost" (after PR4).
- [ ] `OrderControllerIT` currency/unknown-symbol tests: also assert that no order row and no ledger transaction were created (reconciliation alone does not prove it).
- [ ] `AssetService.getAssetDetails` is unused; keep only if PR4 needs it.
- [ ] Future: tradability (trading hours, halts, tick size) belongs to an `instruments` module, not `ledger`; split it out when the first of those rules appears.
- [ ] When a broker arrives: tolerate redelivered `OrderRestedEvent` / `OrderCancelledEvent` by order status (they carry no trade id); revise ADR 0003 §12, which now treats any event for a terminal order as an invariant violation.
- [ ] Later: reconcile `HOLD` balances with live orders (ADR 0003 §15); until then exact balances in `SettlementIT` cover holds.

## Session log

- 2026-12-25: repo connected; context file created.
- 2026-12-25: PR #21 reviewed and approved (tradable-asset check, account lock order, `ASSET_NOT_FOUND` → 404). Resources and plan links added here.
- 2026-12-28: PR #22 settlement reviewed and approved; `SettlementIT` covers full, partial, IOC, buyer-as-maker and multi-trade fills.
- 2026-12-29: PR #23 cancellation reviewed; repeated, concurrent, foreign-order and partially filled cancels covered in `OrderControllerIT`.
