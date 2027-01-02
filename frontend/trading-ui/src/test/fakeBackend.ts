import { vi } from 'vitest';

interface FakeOrder {
  id: string;
  status: string;
  symbol?: string;
  quantity?: number;
  filledQuantity?: number;
}

/** As DevDataSeeder's database has them. */
const INSTRUMENTS = ['AAPL', 'MSFT', 'NVDA'].map((symbol) => ({
  symbol,
  isin: 'US0000000000',
  quantityScale: 0,
  quoteCurrency: 'USD',
  priceScale: 2,
}));

/** An in-memory backend behind fetch. Tests change its fields and the UI sees it on the next request. */
export function fakeBackend() {
  const backend = {
    isDown: false,
    /** Cents on hold by user id; the total is always $100,000.00. */
    held: {} as Record<string, number>,
    /** Newest first, as the real backend returns them. */
    orders: [] as FakeOrder[],
    /** Answers a DELETE. */
    onCancel: (): Response => new Response(null, { status: 202 }),
    /** Answers GET /api/instruments. */
    onInstruments: (): Response | Promise<Response> => Response.json(INSTRUMENTS),
    requests: [] as string[],
  };

  vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
    const url = new URL(String(input), 'http://localhost');
    const method = init?.method ?? 'GET';
    const userId = new Headers(init?.headers).get('X-USER-ID') ?? '';
    backend.requests.push(`${method} ${url.pathname}${url.search}`);

    if (backend.isDown) {
      return new Response(null, { status: 500 });
    }
    if (url.pathname === '/api/portfolio') {
      return Response.json(portfolioJson(userId, backend.held[userId] ?? 0));
    }
    if (url.pathname === '/api/instruments') {
      return backend.onInstruments();
    }
    const orderId = url.pathname.split('/')[3];
    if (orderId && method === 'DELETE') {
      return backend.onCancel();
    }
    if (orderId) {
      return Response.json(orderJson(backend.orders.find((o) => o.id === orderId)!));
    }
    return Response.json(pageJson(backend.orders, url.searchParams));
  });
  return backend;
}

function portfolioJson(userId: string, held: number) {
  const total = 10_000_000;
  return {
    userId,
    positions: [
      { assetCode: 'USD', kind: 'CURRENCY', scale: 2, available: total - held, held, total },
      { assetCode: 'AAPL', kind: 'SECURITY', scale: 0, available: 50, held: 0, total: 50 },
    ],
  };
}

function pageJson(orders: FakeOrder[], params: URLSearchParams) {
  const statuses = params.get('statuses')?.split(',');
  const limit = Number(params.get('limit'));
  const matching = orders.filter((o) => !statuses || statuses.includes(o.status));
  const start = matching.findIndex((o) => o.id === params.get('cursor')) + 1;
  const items = matching.slice(start, start + limit);
  const hasMore = matching.length > start + limit;
  return { items: items.map(orderJson), nextCursor: hasMore ? items.at(-1)!.id : null, hasMore };
}

function orderJson({ symbol = 'AAPL', quantity = 10, filledQuantity = 0, ...order }: FakeOrder) {
  return {
    ...order,
    symbol,
    quantity,
    filledQuantity,
    side: 'BUY',
    timeInForce: 'GTC',
    limitPrice: 15_000,
    heldAmount: quantity * 15_100,
    consumedAmount: filledQuantity * 15_100,
    createdAt: '2027-01-01T10:00:00.123456Z',
  };
}
