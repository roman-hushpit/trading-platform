import type { OrderStatus } from '../../api/orders';
import styles from './StatusBadge.module.scss';

const LABELS: Record<OrderStatus, string> = {
  ACCEPTED: 'Accepted',
  OPEN: 'Open',
  PARTIALLY_FILLED: 'Part filled',
  FILLED: 'Filled',
  CANCELLED: 'Cancelled',
  REJECTED: 'Rejected',
};

/** `isCancelling` wins over the status: the order is still live, but a cancel is on its way. */
export function StatusBadge({
  status,
  isCancelling,
}: {
  status: OrderStatus;
  isCancelling: boolean;
}) {
  if (isCancelling) {
    return <span className={`${styles.badge} ${styles.cancelling}`}>Cancelling…</span>;
  }
  return <span className={`${styles.badge} ${styles[status]}`}>{LABELS[status]}</span>;
}
