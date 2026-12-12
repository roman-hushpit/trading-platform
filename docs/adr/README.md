# Architecture Decision Records

This folder records the significant technical decisions in this project: what was decided, why, and what it costs. Each record follows the format by Michael Nygard: **Context, Decision, Consequences**.

## Index

| ADR                                            | Title                                                       | Status   | Date       | Notes                                                                                                                                              |
|------------------------------------------------|-------------------------------------------------------------|----------|------------|:---------------------------------------------------------------------------------------------------------------------------------------------------|
| [0001](0001-modular-monolith-first.md)         | Start as a modular monolith                                 | Accepted | 2026-12-03 |                                                                                                                                                    |
| [0002](0002-ledger-model-and-order-holds.md)   | Double-Entry Ledger Model, Balance Caching, and Order Holds | Accepted | 2026-12-06 | **Amended by:** [ADR 0003 §12](0003-order-matching-ledger-contract.md#12-fee-and-hold-amount): BUY hold is quantity × limit_price + quantity × fee |
| [0003](0003-order-matching-ledger-contract.md) | Order placement, matching and ledger contract               | Accepted | 2026-12-12 |                                                                                                                                                    |

## Rules

- **One decision per ADR.** Number them in order: `0002-short-title.md`, `0003-…`.
- **Accepted ADRs are never edited.** To change a decision, write a new ADR and mark the old one `Superseded by NNNN`.
- **Write the ADR with the change.** The ADR goes in the same pull request as the code it explains, or before it.
- **Record the alternatives you rejected.** "Why not X?" is the question a reviewer or interviewer will ask.

## Statuses

`Proposed` → `Accepted` → later possibly `Deprecated` or `Superseded by NNNN`.

## Template

```markdown
# N. Title

Date: YYYY-MM-DD
Status: Proposed

## Context

What problem are we solving? What forces and constraints apply?
Which options did we consider?

## Decision

What we will do, stated in full sentences.

## Consequences

### Positive

### Negative

### Follow-ups
```