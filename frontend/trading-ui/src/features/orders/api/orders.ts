import { z } from 'zod';
import { apiDelete, apiGet } from '@/lib/apiClient';

const PAGE_SIZE = 20;

const statusSchema = z.enum([
  'ACCEPTED',
  'OPEN',
  'PARTIALLY_FILLED',
  'FILLED',
  'CANCELLED',
  'REJECTED',
]);

/** Mirrors the fields of OrderDetails.java that the UI shows. Amounts are in minor units. */
const orderSchema = z.object({
  id: z.string(),
  symbol: z.string(),
  side: z.enum(['BUY', 'SELL']),
  timeInForce: z.enum(['GTC', 'IOC']),
  status: statusSchema,
  limitPrice: z.number().int(),
  quantity: z.number().int(),
  filledQuantity: z.number().int(),
  heldAmount: z.number().int(),
  consumedAmount: z.number().int(),
  createdAt: z.iso.datetime(),
});

/** Mirrors OrderPage.java. */
const orderPageSchema = z.object({
  items: z.array(orderSchema),
  nextCursor: z.string().nullable(),
  hasMore: z.boolean(),
});

export type Order = z.infer<typeof orderSchema>;
export type OrderStatus = z.infer<typeof statusSchema>;
export type OrderPage = z.infer<typeof orderPageSchema>;
export type OrderFilter = 'all' | 'active' | 'closed';

/** Statuses of an order that can still trade or be cancelled. Mirrors OrderEntity.isLive(). */
const LIVE: readonly OrderStatus[] = ['ACCEPTED', 'OPEN', 'PARTIALLY_FILLED'];

const STATUSES: Record<OrderFilter, readonly OrderStatus[]> = {
  all: [],
  active: LIVE,
  closed: ['FILLED', 'CANCELLED', 'REJECTED'],
};

export function isLive(order: Order): boolean {
  return LIVE.includes(order.status);
}

/** What the order still holds: money for a BUY, shares for a SELL. A closed order holds nothing. */
export function heldNow(order: Order): number {
  return isLive(order) ? order.heldAmount - order.consumedAmount : 0;
}

/** One page, newest orders first. `cursor` is the nextCursor of the previous page. */
export function fetchOrders(
  userId: string,
  filter: OrderFilter,
  cursor: string | null,
  signal?: AbortSignal,
): Promise<OrderPage> {
  const params = new URLSearchParams({ limit: String(PAGE_SIZE) });
  if (STATUSES[filter].length > 0) {
    params.set('statuses', STATUSES[filter].join(','));
  }
  if (cursor !== null) {
    params.set('cursor', cursor);
  }
  return apiGet(`/api/orders?${params}`, { userId, signal, schema: orderPageSchema });
}

export function fetchOrder(userId: string, orderId: string): Promise<Order> {
  return apiGet(`/api/orders/${orderId}`, { userId, schema: orderSchema });
}

/** Resolves when the server has accepted the request. The order may still be live: see useCancelOrder. */
export function requestCancel(userId: string, orderId: string): Promise<void> {
  return apiDelete(`/api/orders/${orderId}`, { userId });
}
