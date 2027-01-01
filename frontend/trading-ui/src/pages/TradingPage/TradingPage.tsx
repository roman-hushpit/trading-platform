import { useState } from 'react';
import {
  CashSummary,
  cashOf,
  PositionList,
  securitiesOf,
  usePortfolio,
} from '@/features/portfolio';
import { DEV_USERS, UserSwitcher } from '@/features/users';
import { ConnectionBanner } from '@/components/feedback/ConnectionBanner/ConnectionBanner';
import { Logo } from '@/components/ui/Logo/Logo';
import styles from './TradingPage.module.scss';

/** The only screen so far: puts the features together and has no business logic. */
export function TradingPage() {
  const [userId, setUserId] = useState<string>(DEV_USERS[0].id);
  const { portfolio, receivedAt, problem, retryNow } = usePortfolio(userId);

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <Logo />
        <CashSummary cash={portfolio && cashOf(portfolio)} />
        <UserSwitcher userId={userId} onChange={setUserId} />
      </header>

      {problem && (
        <ConnectionBanner error={problem} dataFrom={receivedAt} onRetry={() => void retryNow()} />
      )}

      <main className={problem ? styles.stale : undefined}>
        <PositionList positions={portfolio && securitiesOf(portfolio)} />
      </main>
    </div>
  );
}
