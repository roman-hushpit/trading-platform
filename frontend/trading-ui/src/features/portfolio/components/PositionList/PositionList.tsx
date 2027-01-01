import { formatQuantity } from '@/utils/format';
import { Skeleton } from '@/components/ui/Skeleton/Skeleton';
import { HoldBar } from '../HoldBar/HoldBar';
import type { Position } from '../../api/portfolio';
import styles from './PositionList.module.scss';

/** `positions` is undefined while the portfolio is loading. */
export function PositionList({ positions }: { positions: Position[] | undefined }) {
  return (
    <section className={styles.panel} aria-label="Positions" aria-busy={positions === undefined}>
      <h2 className={styles.title}>Positions</h2>
      {positions === undefined && <Skeleton width="100%" height={96} />}
      {positions?.length === 0 && <p className={styles.empty}>You don’t own any shares yet.</p>}
      {positions && positions.length > 0 && (
        <ul className={styles.list}>
          {positions.map((position) => (
            <PositionCard key={position.assetCode} position={position} />
          ))}
        </ul>
      )}
    </section>
  );
}

function PositionCard({ position }: { position: Position }) {
  const { assetCode, scale, available, held, total } = position;

  return (
    <li className={styles.card}>
      <div className={styles.row}>
        <strong className={styles.code}>{assetCode}</strong>
        <span>{formatQuantity(total, scale)} shares</span>
      </div>
      <HoldBar position={position} />
      <div className={styles.legend}>
        <span>{formatQuantity(available, scale)} available</span>
        <span className={styles.held}>{formatQuantity(held, scale)} held</span>
      </div>
    </li>
  );
}
