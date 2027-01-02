# UI design

The design of the Zvid trading screen, made in Claude Design.

- **Live canvas:** [Торговий екран](https://claude.ai/artifact/Kj9xAACFnwNe1cwL9rsfzH) (private)
- **Source:** `source/`, a snapshot of the canvas from 2026-12-31. The files need the Claude Design editor to render; here they are a reference for layout, colours and texts. The canvas is the original: export it again after a change.

| File                                             | Screen                                              |
|--------------------------------------------------|-----------------------------------------------------|
| `Main.dc.html`                                   | The whole screen: markup, styles and a mock engine  |
| `MainNow.dc.html`                                | Stage 1: only what the API returns today            |
| `StateLoading.dc.html`, `StateEmpty.dc.html`     | Loading; a user without orders                      |
| `StateOffline.dc.html`                           | The server does not answer                          |
| `StateInvalid.dc.html`, `StateRejected.dc.html`  | Invalid form; order rejected for insufficient funds |

## Decisions

- Dark green theme. Green is buy, orange is sell, yellow is money or shares on hold. These colours mean nothing else.
- The order form is one row across the top. The price chart and the order book (Stage 2) take the place of the "orders by price" map without moving anything else.
- When the server is down, old data stays visible but dimmed, with its time. Placing and cancelling are disabled.
- Cancel asks for a confirmation inside the row (not on the canvas). `Keep` covers the `Cancel` button and has the focus, so a double click changes nothing.
- Limit prices in the order list have a currency sign (not on the canvas), because orders can be in different currencies.
- `n/a` stands for a number whose instrument is unknown: the instruments did not load, or the symbol is no longer tradable. Such an order can still be cancelled.
- Colours live in `frontend/trading-ui/src/styles/_tokens.scss` as CSS variables.
