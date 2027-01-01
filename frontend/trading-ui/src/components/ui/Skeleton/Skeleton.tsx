import styles from './Skeleton.module.scss';

interface SkeletonProps {
  width: string;
  height: number;
}

/** A grey placeholder that keeps the place of data that is still loading. */
export function Skeleton({ width, height }: SkeletonProps) {
  return <div className={styles.skeleton} style={{ width, height }} aria-hidden="true" />;
}
