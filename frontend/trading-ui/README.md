# Trading UI

Web client for the **Trading Platform**: a paper-trading stock exchange. Traders log in, place orders, watch the live order book and price chart, and track their portfolio and P&L. All data comes from the `trading-core` backend.

<!-- TODO: add a screenshot or GIF here once the first real screen exists -->

> **Status:** <!-- "Week 1: project setup, backend health check" -->

---

## Tech stack

| Area         | Choice                                                        |
| ------------ | ------------------------------------------------------------- |
| Build        | Vite                                                          |
| Language     | TypeScript (strict, `noUncheckedIndexedAccess`)               |
| UI           | React 19                                                      |
| Linting      | ESLint (typescript-eslint, react-hooks)                       |
| Server state | TanStack Query: cache, polling, retries                       |
| Client state | React `useState`; no library until it is needed               |
| API client   | `fetch` in `src/lib/apiClient.ts`, responses checked with zod |
| Charts       | <!-- TODO: e.g. Lightweight Charts -->                        |
| Styles       | SCSS Modules, colours as CSS variables in `src/styles`        |
| Tests        | Vitest + Testing Library                                      |

---

## Getting started

### Prerequisites

- Node version from `.nvmrc` (`nvm use` in this folder)
- The backend running on `http://localhost:8080` (see [backend README](../../backend/trading-core/README.md))

### Run locally

```bash
nvm use
npm ci
npm run dev
```

The app runs on <http://localhost:5173>. During development, Vite proxies backend calls, so components never hardcode the backend URL.

| Path        | Proxied to              |
| ----------- | ----------------------- |
| `/actuator` | `http://localhost:8080` |
| `/api`      | `http://localhost:8080` |

---

## Scripts

| Command             | What it does                                       |
| ------------------- | -------------------------------------------------- |
| `npm run dev`       | Start the dev server with hot reload               |
| `npm run build`     | Type-check and build for production into `dist/`   |
| `npm run preview`   | Serve the production build locally                 |
| `npm run lint`      | Run ESLint                                         |
| `npm run typecheck` | Run the TypeScript compiler without emitting files |
| `npm test`          | Run the unit tests once                            |

---

## Project structure

```
src/
  main.tsx              entry point: fonts, global styles, <App />
  App.tsx               global setup around the pages
  pages/                one folder per screen: puts features together, no business logic
    TradingPage/
  features/             one folder per domain, like a backend module
    portfolio/
      index.ts          public API of the feature
      api/              response types, requests, pure functions over them
      hooks/            usePortfolio
      components/       one folder per component: .tsx, .module.scss, .test.tsx
    instruments/        tradable instruments: currency and scales, cached for an hour
    orders/             the order list: filters, pages, cancelling
    users/              the dev user switcher (removed in Stage 3)
  components/           shared components that know nothing about the business
    ui/                 Logo, Skeleton
    feedback/           ConnectionBanner
  lib/                  setup and wrappers of technical things: apiClient, polling and retries
  utils/                pure functions without React: format
  styles/
    _tokens.scss        colours, fonts, radii as CSS variables
    _mixins.scss        reusable groups of styles
    global.scss         reset and base styles, loaded once
  test/                 test setup, an in-memory fake backend
```

The structure follows [How to Structure a Scalable React Project (2026 Guide)](https://medium.com/@kasunnadeera100/how-to-structure-a-scalable-react-project-2026-guide-d533298dff24).

- Dependencies go one way: `pages` → `features` → `components`, `lib`, `utils`. Features do not import each other. ESLint checks this.
- A feature is imported only through its `index.ts`.
- Code used by one feature stays in that feature; it moves to a shared folder when a second one needs it.
- A test and the styles live next to the component.
- Folders appear with their first file: `routes/` with the login page, `store/` when several features share UI state.

---

## Conventions

- No `any`; external data is typed as `unknown` until it's checked.
- Components never call `fetch` with a full URL; all backend calls go through `src/lib/apiClient.ts`.
- Amounts stay integers in minor units; only `src/utils/format.ts` turns them into text.
- The currency and scales of an order come from its instrument, never from a constant. An unknown instrument shows `n/a`, not a raw number.
- A feature that needs data of another feature declares the type it needs; the page passes the data in.
- Components get data through props. Pages call the data hooks.
- `Component.tsx` has its styles next to it in `Component.module.scss`.

---

## Screens

| Screen                     | Status        |
| -------------------------- | ------------- |
| Cash and positions         | Done          |
| Login                      | <!-- TODO --> |
| Place order                | <!-- TODO --> |
| My orders                  | Done          |
| Order book                 | <!-- TODO --> |
| Price chart                | <!-- TODO --> |
| Portfolio and P&L          | <!-- TODO --> |
| Admin: users and audit log | <!-- TODO --> |

---

## Testing

`npm test` runs unit and component tests; they replace `fetch` and do not need the backend.
