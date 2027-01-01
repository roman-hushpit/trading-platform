import { InvalidResponseError, isRetryable } from '@/lib/apiClient';
import { formatTime } from '@/utils/format';
import styles from './ConnectionBanner.module.scss';

interface ConnectionBannerProps {
  error: Error;
  /** When the data on the screen was received; undefined if there is none yet. */
  dataFrom: number | undefined;
  onRetry: () => void;
}

export function ConnectionBanner({ error, dataFrom, onRetry }: ConnectionBannerProps) {
  const details = isRetryable(error) ? 'Retrying every 5 seconds.' : error.message;

  return (
    <div className={styles.banner} role="alert">
      <div className={styles.text}>
        <strong className={styles.title}>{titleOf(error)}</strong>
        <p>
          {dataFrom !== undefined && `You are seeing data from ${formatTime(dataFrom)}. `}
          {details}
        </p>
      </div>
      <button type="button" className={styles.retry} onClick={onRetry}>
        Retry now
      </button>
    </div>
  );
}

function titleOf(error: Error): string {
  if (error instanceof InvalidResponseError) {
    return 'Unexpected response from the server';
  }
  return isRetryable(error) ? 'Can’t reach the server' : 'The server refused the request';
}
