import { describe, expect, it, vi } from 'vitest';
import { fetchOrders, heldNow, type Order, type OrderStatus } from './orders';

function order(status: OrderStatus): Order {
  return {
    id: 'o-1',
    symbol: 'AAPL',
    side: 'BUY',
    timeInForce: 'GTC',
    status,
    limitPrice: 15_000,
    quantity: 10,
    filledQuantity: 5,
    heldAmount: 151_000,
    consumedAmount: 75_100,
    createdAt: '2027-01-01T10:00:00Z',
  };
}

describe('heldNow', () => {
  it('is the part of the hold that trades have not consumed yet', () => {
    expect(heldNow(order('PARTIALLY_FILLED'))).toBe(75_900);
  });

  it('is zero for a closed order, because the rest was released', () => {
    expect(heldNow(order('CANCELLED'))).toBe(0);
  });
});

describe('fetchOrders', () => {
  it.each([
    ['all', null, { limit: '20' }],
    ['active', null, { limit: '20', statuses: 'ACCEPTED,OPEN,PARTIALLY_FILLED' }],
    ['closed', 'o-7', { limit: '20', statuses: 'FILLED,CANCELLED,REJECTED', cursor: 'o-7' }],
  ] as const)('asks for %s orders after %s', async (filter, cursor, expected) => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValue(Response.json({ items: [], nextCursor: null, hasMore: false }));

    await fetchOrders('user-1', filter, cursor);

    const url = new URL(String(fetchSpy.mock.calls[0]?.[0]), 'http://localhost');
    expect(url.pathname).toBe('/api/orders');
    expect(Object.fromEntries(url.searchParams)).toEqual(expected);
  });
});
