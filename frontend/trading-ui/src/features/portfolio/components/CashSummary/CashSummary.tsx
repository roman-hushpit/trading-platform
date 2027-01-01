import { formatMoney } from '@/utils/format';
import { Skeleton } from '@/components/ui/Skeleton/Skeleton';
import { HoldBar } from '../HoldBar/HoldBar';
import type { Position } from '../../api/portfolio';
import styles from './CashSummary.module.scss';

/** `cash` is undefined while the portfolio is loading. */
export function CashSummary({ cash }: { cash: Position | undefined }) {
  return (
    <section className={styles.summary} aria-label="Cash" aria-busy={cash === undefined}>
      <div>
        <div className={styles.label}>Available cash</div>
        {cash ? (
          <div className={styles.amount}>
            {formatMoney(cash.available, cash.assetCode, cash.scale)}
          </div>
        ) : (
          <Skeleton width="130px" height={28} />
        )}
      </div>
      <div className={styles.details}>
        {cash ? (
          <>
            <HoldBar position={cash} />
            <div className={styles.legend}>
              <span>
                Held{' '}
                <strong className={styles.held}>
                  {formatMoney(cash.held, cash.assetCode, cash.scale)}
                </strong>
              </span>
              <span>Total {formatMoney(cash.total, cash.assetCode, cash.scale)}</span>
            </div>
          </>
        ) : (
          <Skeleton width="100%" height={8} />
        )}
      </div>
    </section>
  );
}
