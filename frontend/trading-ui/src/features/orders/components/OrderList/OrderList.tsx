import { Skeleton } from '@/components/ui/Skeleton/Skeleton';
import type { OrderFilter } from '../../api/orders';
import type { useCancelOrder } from '../../hooks/useCancelOrder';
import type { useOrders } from '../../hooks/useOrders';
import { OrderTable, type OrderInstrument } from '../OrderTable/OrderTable';
import styles from './OrderList.module.scss';

const FILTERS: { value: OrderFilter; label: string; emptyTitle: string; emptyText: string }[] = [
  {
    value: 'all',
    label: 'All',
    emptyTitle: 'No orders yet',
    emptyText: 'Your first order will show up here.',
  },
  {
    value: 'active',
    label: 'Active',
    emptyTitle: 'No active orders',
    emptyText: 'Orders waiting in the book will show up here.',
  },
  {
    value: 'closed',
    label: 'Closed',
    emptyTitle: 'No closed orders',
    emptyText: 'Filled, cancelled and rejected orders will show up here.',
  },
];

interface OrderListProps {
  list: ReturnType<typeof useOrders>;
  cancellation: ReturnType<typeof useCancelOrder>;
  /** By symbol; undefined while they are loading. The list waits for them, so numbers never jump. */
  instruments: ReadonlyMap<string, OrderInstrument> | undefined;
  /** false while the server does not answer: the list may be out of date. */
  isOnline: boolean;
}

export function OrderList({ list, cancellation, instruments, isOnline }: OrderListProps) {
  const { orders, filter, setFilter } = list;
  const isLoading = orders === undefined || instruments === undefined;

  return (
    <section className={styles.panel} aria-label="My orders" aria-busy={isLoading}>
      <div className={styles.header}>
        <h2 className={styles.title}>My orders</h2>
        <div className={styles.filters} role="group" aria-label="Filter orders">
          {FILTERS.map(({ value, label }) => (
            <button
              key={value}
              type="button"
              className={styles.filter}
              aria-pressed={value === filter}
              onClick={() => setFilter(value)}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      {isLoading && <LoadingRows />}
      {!isLoading && orders.length === 0 && <EmptyList filter={filter} />}
      {!isLoading && orders.length > 0 && (
        <OrderTable
          orders={orders}
          instruments={instruments}
          cancellations={cancellation.cancellations}
          canCancel={isOnline}
          onCancel={cancellation.cancel}
        />
      )}

      {!isLoading && list.hasMore && (
        <button
          type="button"
          className={styles.more}
          disabled={!isOnline || list.isLoadingMore}
          onClick={list.loadMore}
        >
          {list.isLoadingMore ? 'Loading…' : 'Load more'}
        </button>
      )}
    </section>
  );
}

function LoadingRows() {
  return (
    <div className={styles.loading}>
      <Skeleton width="100%" height={34} />
      <Skeleton width="100%" height={34} />
      <Skeleton width="100%" height={34} />
    </div>
  );
}

function EmptyList({ filter }: { filter: OrderFilter }) {
  const texts = FILTERS.find(({ value }) => value === filter);

  return (
    <div className={styles.empty}>
      <h3 className={styles.emptyTitle}>{texts?.emptyTitle}</h3>
      <p>{texts?.emptyText}</p>
    </div>
  );
}
