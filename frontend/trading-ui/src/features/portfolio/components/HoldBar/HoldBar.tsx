import type { Position } from '../../api/portfolio';
import styles from './HoldBar.module.scss';

/** Shows which part of a balance is available and which is held by orders. */
export function HoldBar({ position }: { position: Position }) {
  const { available, held, total } = position;
  const percent = (part: number) => (total === 0 ? '0%' : `${(part / total) * 100}%`);

  return (
    <div className={styles.track} aria-hidden="true">
      <div className={styles.available} style={{ width: percent(available) }} />
      <div className={styles.held} style={{ width: percent(held) }} />
    </div>
  );
}
