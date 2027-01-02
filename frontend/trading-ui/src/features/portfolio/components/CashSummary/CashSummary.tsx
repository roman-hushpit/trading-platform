import { formatMoney } from '@/utils/format';
import { Skeleton } from '@/components/ui/Skeleton/Skeleton';
import { HoldBar } from '../HoldBar/HoldBar';
import type { Position } from '../../api/portfolio';
import styles from './CashSummary.module.scss';

/** Shows one balance per currency. `cash` is undefined while the portfolio is loading. */
export function CashSummary({ cash }: { cash: Position[] | undefined }) {
  return (
    <section className={styles.summary} aria-label="Cash" aria-busy={cash === undefined}>
      {cash === undefined && <LoadingBalance />}
      {cash?.length === 0 && <p className={styles.label}>No cash yet</p>}
      {cash?.map((position) => (
        <CashBalance key={position.assetCode} position={position} />
      ))}
    </section>
  );
}

function CashBalance({ position }: { position: Position }) {
  const format = (amount: number) => formatMoney(amount, position.assetCode, position.scale);

  return (
    <div className={styles.balance}>
      <div>
        <div className={styles.label}>Available {position.assetCode}</div>
        <div className={styles.amount}>{format(position.available)}</div>
      </div>
      <div className={styles.details}>
        <HoldBar position={position} />
        <div className={styles.legend}>
          <span>
            Held <strong className={styles.held}>{format(position.held)}</strong>
          </span>
          <span>Total {format(position.total)}</span>
        </div>
      </div>
    </div>
  );
}

function LoadingBalance() {
  return (
    <div className={styles.balance}>
      <div>
        <div className={styles.label}>Available cash</div>
        <Skeleton width="130px" height={28} />
      </div>
      <div className={styles.details}>
        <Skeleton width="100%" height={8} />
      </div>
    </div>
  );
}
