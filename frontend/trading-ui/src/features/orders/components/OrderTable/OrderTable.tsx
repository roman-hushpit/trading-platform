import { ApiError } from '@/lib/apiClient';
import { formatMoney, formatQuantity, formatWhen } from '@/utils/format';
import { heldNow, isLive, type Order } from '../../api/orders';
import { explain, type Cancellation } from '../../hooks/useCancelOrder';
import { CancelControl } from '../CancelControl/CancelControl';
import { StatusBadge } from '../StatusBadge/StatusBadge';
import styles from './OrderTable.module.scss';

/** In the order of the columns in the header. */
const COLUMN_WIDTHS = ['14%', '8%', '11%', '16%', '13%', '16%', '12%', '10%'];

/** Shown instead of a number whose currency or scale is unknown: a raw 25000 looks like a real price. */
const UNKNOWN = 'n/a';

/**
 * What the table needs to know about an instrument. Declared here, because features do not import
 * each other: any object with these fields fits.
 */
export interface OrderInstrument {
  quoteCurrency: string;
  priceScale: number;
  quantityScale: number;
}

interface OrderTableProps {
  orders: Order[];
  /** By symbol. An order of an unknown instrument is still shown and can be cancelled. */
  instruments: ReadonlyMap<string, OrderInstrument>;
  cancellations: ReadonlyMap<string, Cancellation>;
  canCancel: boolean;
  onCancel: (orderId: string) => void;
}

export function OrderTable({
  orders,
  instruments,
  cancellations,
  canCancel,
  onCancel,
}: OrderTableProps) {
  return (
    <div className={styles.scroll}>
      <table className={styles.table}>
        <colgroup>
          {COLUMN_WIDTHS.map((width, index) => (
            <col key={index} style={{ width }} />
          ))}
        </colgroup>
        <thead>
          <tr>
            <th scope="col">Instrument</th>
            <th scope="col">Side</th>
            <th scope="col" className={styles.number}>
              Limit
            </th>
            <th scope="col" className={styles.number}>
              Filled
            </th>
            <th scope="col" className={styles.number}>
              On hold
            </th>
            <th scope="col">Status</th>
            <th scope="col" className={styles.number}>
              Time
            </th>
            <th scope="col" aria-label="Actions" />
          </tr>
        </thead>
        <tbody>
          {orders.map((order) => (
            <OrderRow
              key={order.id}
              order={order}
              instrument={instruments.get(order.symbol)}
              cancellation={cancellations.get(order.id)}
              canCancel={canCancel}
              onCancel={() => onCancel(order.id)}
            />
          ))}
        </tbody>
      </table>
    </div>
  );
}

interface OrderRowProps {
  order: Order;
  instrument: OrderInstrument | undefined;
  cancellation: Cancellation | undefined;
  canCancel: boolean;
  onCancel: () => void;
}

function OrderRow({ order, instrument, cancellation, canCancel, onCancel }: OrderRowProps) {
  const isBuy = order.side === 'BUY';
  const sideText = isBuy ? 'Buy' : 'Sell';
  const sideClass = isBuy ? styles.buy : styles.sell;
  const time = formatWhen(Date.parse(order.createdAt));
  const isCancelling = cancellation?.isPending === true && isLive(order);
  const message = messageOf(order, cancellation);

  return (
    <tr>
      <th scope="row">
        {order.symbol} <span className={styles.muted}>{order.timeInForce}</span>
      </th>
      <td>
        <span className={sideClass}>{sideText}</span>
      </td>
      <td className={styles.number}>{moneyText(order.limitPrice, instrument)}</td>
      <td className={styles.number}>
        <div className={styles.filled}>
          <div className={styles.track} aria-hidden="true">
            <div
              className={sideClass}
              style={{ width: `${(order.filledQuantity / order.quantity) * 100}%` }}
            />
          </div>
          {filledText(order, instrument)}
        </div>
      </td>
      <td className={styles.number}>{holdText(order, instrument)}</td>
      <td>
        <StatusBadge status={order.status} isCancelling={isCancelling} />
        {message && (
          <p className={styles.message} role="status">
            {message}
          </p>
        )}
      </td>
      <td className={`${styles.number} ${styles.muted}`}>{time}</td>
      <td className={styles.action}>
        {isLive(order) && !isCancelling && (
          <CancelControl
            orderName={`${sideText.toLowerCase()} ${nameText(order, instrument, time)}`}
            disabled={!canCancel}
            onConfirm={onCancel}
          />
        )}
      </td>
    </tr>
  );
}

function moneyText(amount: number, instrument: OrderInstrument | undefined): string {
  return instrument
    ? formatMoney(amount, instrument.quoteCurrency, instrument.priceScale)
    : UNKNOWN;
}

function filledText(order: Order, instrument: OrderInstrument | undefined): string {
  if (!instrument) {
    return UNKNOWN;
  }
  const { quantityScale } = instrument;
  return `${formatQuantity(order.filledQuantity, quantityScale)} / ${formatQuantity(order.quantity, quantityScale)}`;
}

/** Tells orders apart for screen readers: by quantity and price, or by time if those are unknown. */
function nameText(order: Order, instrument: OrderInstrument | undefined, time: string): string {
  if (!instrument) {
    return `${order.symbol} from ${time}`;
  }
  const quantity = formatQuantity(order.quantity, instrument.quantityScale);
  return `${quantity} ${order.symbol} at ${moneyText(order.limitPrice, instrument)}`;
}

function holdText(order: Order, instrument: OrderInstrument | undefined): string {
  const held = heldNow(order);
  if (held === 0) {
    return '–';
  }
  if (order.side === 'BUY') {
    return moneyText(held, instrument);
  }
  return instrument ? `${formatQuantity(held, instrument.quantityScale)} sh` : UNKNOWN;
}

function messageOf(order: Order, cancellation: Cancellation | undefined): string | undefined {
  if (!cancellation?.error) {
    return undefined;
  }
  // "Try again" makes no sense once the order is closed. The server's own reason still does.
  const { error } = cancellation;
  const isRefusal = error instanceof ApiError && error.isClientError;
  return isLive(order) || isRefusal ? explain(error) : undefined;
}
