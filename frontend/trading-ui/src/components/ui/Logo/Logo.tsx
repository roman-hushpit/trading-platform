import styles from './Logo.module.scss';

export function Logo() {
  return (
    <div className={styles.logo}>
      <svg width="34" height="34" viewBox="0 0 32 32" aria-hidden="true">
        <path d="M6 29V17A10 10 0 0 1 13 7.5" fill="none" stroke="#2f8fff" strokeWidth="6" />
        <path d="M26 29V17A10 10 0 0 0 19 7.5" fill="none" stroke="#ffd60a" strokeWidth="6" />
        <path d="M13.2 2.2H18.8L17.2 11H14.8Z" fill="#f4f2f0" />
      </svg>
      <h1 className={styles.name}>Zvid</h1>
    </div>
  );
}
