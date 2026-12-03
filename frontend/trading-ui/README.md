# Trading UI

Web client for the **Trading Platform**: a paper-trading stock exchange. Traders log in, place orders, watch the live order book and price chart, and track their portfolio and P&L. All data comes from the `trading-core` backend.

<!-- TODO: add a screenshot or GIF here once the first real screen exists -->

> **Status:** <!-- "Week 1: project setup, backend health check" -->

---

## Tech stack

| Area         | Choice                                                      |
| ------------ | ----------------------------------------------------------- |
| Build        | Vite                                                        |
| Language     | TypeScript (strict, `noUncheckedIndexedAccess`)             |
| UI           | React 19                                                    |
| Linting      | ESLint (typescript-eslint, react-hooks)                     |
| Server state | <!-- TODO: e.g. TanStack Query, when added -->              |
| Client state | <!-- TODO: e.g. Zustand, when added -->                     |
| API client   | <!-- TODO: e.g. generated from the backend OpenAPI spec --> |
| Charts       | <!-- TODO: e.g. Lightweight Charts -->                      |
| Tests        | <!-- TODO: e.g. Vitest + Testing Library, Playwright -->    |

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

| Command                 | What it does                                       |
| ----------------------- | -------------------------------------------------- |
| `npm run dev`           | Start the dev server with hot reload               |
| `npm run build`         | Type-check and build for production into `dist/`   |
| `npm run preview`       | Serve the production build locally                 |
| `npm run lint`          | Run ESLint                                         |
| `npm run typecheck`     | Run the TypeScript compiler without emitting files |
| <!-- TODO: npm test --> | <!-- TODO -->                                      |

---

## Project structure

```
src/
  main.tsx            entry point
  App.tsx             root component
  <!-- TODO: e.g. api/, features/orders/, features/order-book/, components/ -->
```

<!-- TODO: explain the folder convention you choose (by feature or by type) and why -->

---

## Conventions

- No `any`; external data is typed as `unknown` until it's checked.
- Components never call `fetch` with a full URL; all backend calls go through <!-- TODO: the API layer -->.
- <!-- TODO: naming, file layout, state rules -->

---

## Screens

| Screen                     | Status        |
| -------------------------- | ------------- |
| Backend health check       | Done          |
| Login                      | <!-- TODO --> |
| Place order                | <!-- TODO --> |
| My orders                  | <!-- TODO --> |
| Order book                 | <!-- TODO --> |
| Price chart                | <!-- TODO --> |
| Portfolio and P&L          | <!-- TODO --> |
| Admin: users and audit log | <!-- TODO --> |

---

## Testing

<!-- TODO: how to run unit and end-to-end tests, and what each covers -->
