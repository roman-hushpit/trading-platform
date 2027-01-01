# Mentoring context

Read this first at the start of every session. Update it at the end of each session.

- **Repo:** https://github.com/roman-hushpit/trading-platform (default branch `develop`)
- **Plan:** [Trading Platform Project: 5-Month Plan](https://claude.ai/artifact/LFsDMeuEfsDQ6CgHkpC1JP) — stages, gates, frontend track, ground rules (Claude Doc, private to Roman)
- **Learning resources:** [Ресурси для навчання: леджер, трейдинг, senior Java](https://claude.ai/artifact/HD1GFak8ci2mo5oCUkhSWE) — books, articles, talks, podcasts; ★ marks where to start (Claude Doc, private to Roman)
- **Decisions:** `docs/adr/` — ADR 0003 is the current contract for orders, matching, ledger and settlement
- **Design:** `docs/design/` — the Zvid trading screen, its states and the link to the canvas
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
- Deadlines are not a driver; understanding is.
- Frontend: Claude writes most of the code in small PRs and explains structure, data flow and key concepts; Roman reviews for understanding, not for frontend mastery.

## Decisions for the UI stage

- UI first, Keycloak in Stage 3 (login only, users created manually in a realm file).
- Current user: `CurrentUserProvider` interface. Now it reads the `X-USER-ID` header and accepts only the two seeded users (temporary, removed in Stage 3); in Stage 3 it reads `sub` from the JWT. Used only in controllers; services keep taking `PlatformUser` as a parameter.
- New module `portfolio` (`portfolio → ledger`, never back): `GET /api/portfolio` for balances, no tables of its own. `ledger` owns balances and exposes them through a Java API.
- Balances: read `USER` and `HOLD` in one query, never create accounts on `GET`; the API says `available` / `held` / `total`.
- Amounts are integers in minor units with `scale` next to them; only the UI formats them.
- All REST endpoints live under `/api`, so they never clash with UI routes; ADRs omit the prefix.
- Order list: `GET /api/orders?statuses=&limit=&cursor=`, newest first. `statuses` is a comma-separated list; without it all orders are returned. Pass `nextCursor` back as `cursor` with the same `statuses` while `hasMore` is true.
- Order tabs: Active = `ACCEPTED`, `OPEN`, `PARTIALLY_FILLED`; Closed = `FILLED`, `CANCELLED`, `REJECTED`. No counters on the tabs: the API does not return totals.
- Cancel: `DELETE /api/orders/{id}` returns `202` (accepted, not cancelled yet), `204` (already cancelled) or `409` (filled or rejected).
- Validation errors: `400` with `violations`, always a list of `field: message`.
- The UI hides positions with `total = 0`, except USD: an empty security account stays after a rejected BUY or a full sale.
- The platform is called Zvid in the UI. The repo and Java packages keep their names.
- UI code comes as patches: Claude has no write access to the repo.
- UI libraries: TanStack Query (server state), zod (response validation), SCSS Modules with colours as CSS variables in `src/styles/_tokens.scss`.

## Frontend guide

Follow this in every UI patch. It is based on [How to Structure a Scalable React Project (2026 Guide)](https://medium.com/@kasunnadeera100/how-to-structure-a-scalable-react-project-2026-guide-d533298dff24); the folder tree is in `frontend/trading-ui/README.md`.

- Split by feature: `features/<name>/{api,hooks,components}` with `index.ts` as the public API. Features never import each other.
- Dependencies: `pages` → `features` → `components`, `lib`, `utils`. ESLint checks this.
- `pages/` are thin: they put features together. `components/` know nothing about the business. `lib/` wraps technical things, `utils/` are pure functions without React.
- One folder per component with its `.module.scss` and `.test.tsx`.
- Server state only in TanStack Query. Client state in `useState`; Zustand only when several features share UI state.
- `styles/` holds only tokens, mixins and the reset.
- Folders appear with their first file, never in advance.
- Different from the guide on purpose: SCSS Modules instead of Tailwind, our `fetch` client instead of axios.

## Next

1. UI patch 2: order list with cancel.
2. UI patch 3: order form and the "orders by price" map. Open question: where the UI gets the list of tradable instruments, since `GET /api/portfolio` returns only what the user holds.

## Where we are

- **Stage 1** (modular monolith). Gate: two users trade one stock through the UI and balances reconcile. Target ~10 January (originally end of December).
- **Merged:** ledger (postings, holds, retry, advisory lock), `AccountService`, `POST /orders`, ADR 0003, matching worker and engine (PR #20), tradable-asset check in `POST /orders` and deterministic account lock order via `hibernate.order_updates` with `AccountLockOrderIT` (PR #21).
- **Merged:** settlement in orders (PR #22): `order_fills`, `TRADE`, order statuses, `HOLD_RELEASE`, IOC remainder, §15 reconciliation in `SettlementIT`.
- **Merged:** order lookup and cancellation end to end (PR23): `GET` and `DELETE /orders/{orderId}`, idempotent `CANCEL`.
- **Merged:** portfolio and order list for the UI (PR #24): `GET /api/portfolio`, `GET /api/orders` with a cursor, `CurrentUserProvider`, two dev users in `DevDataSeeder`.
- **UI design:** done, see `docs/design/`.
- **Merged:** UI patch 1 (PR #26): scaffold, user switcher, cash and positions, loading and server-down states; structure from the frontend guide.
- **Backend for UI patch 2:** status filter in `GET /api/orders` (`OrderSpecifications`, `findCursorPage`).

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
- [ ] Stage 3 (Keycloak): delete `DevDataSeeder` and the header-based `CurrentUserProviderImpl`; users come from the realm file.
- [ ] Later: index `orders.orders (user_id, id DESC)` for the order list, once there are many orders per user.

## Session log

- 2026-12-25: repo connected; context file created.
- 2026-12-25: PR #21 reviewed and approved (tradable-asset check, account lock order, `ASSET_NOT_FOUND` → 404). Resources and plan links added here.
- 2026-12-28: PR #22 settlement reviewed and approved; `SettlementIT` covers full, partial, IOC, buyer-as-maker and multi-trade fills.
- 2026-12-29: PR #23 cancellation reviewed; repeated, concurrent, foreign-order and partially filled cancels covered in `OrderControllerIT`.
- 2026-12-31: PR #24 reviewed: portfolio, order pagination, `/api` prefix; `BaseIT.cleanUp` deletes matching commands first, which fixed orphan book entries between tests.
- 2026-12-31: UI design finished in Claude Design (name Zvid, green theme, one screen and five states); UI patch 1 prepared.
- 2027-01-01: PR #26 reviewed: UI scaffold, portfolio screen; `InvalidResponseError` and `isRetryable` in `apiClient`, ESLint blocks relative imports between features.
- 2027-01-01: status filter for the order list reviewed; filter and cursor work in one query, an unknown status returns `400`.