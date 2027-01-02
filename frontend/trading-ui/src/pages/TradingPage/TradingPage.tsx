import { useState } from 'react';
import { useInstruments } from '@/features/instruments';
import { OrderList, useCancelOrder, useOrders } from '@/features/orders';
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
  const portfolio = usePortfolio(userId);
  const orders = useOrders(userId);
  const instruments = useInstruments();
  // Features do not know each other, so the page tells the portfolio that a hold was released.
  const cancellation = useCancelOrder(userId, () => void portfolio.refresh());

  // Without live data nothing on the screen can be trusted. Without instruments only prices are missing.
  const liveProblem = portfolio.problem ?? orders.problem;
  const isOnline = !liveProblem;
  // One banner for all requests: for the user it is the same server.
  const problem = liveProblem ?? instruments.problem;
  const received = [portfolio.receivedAt, orders.receivedAt].filter((time) => time !== undefined);
  const dataFrom = !isOnline && received.length > 0 ? Math.min(...received) : undefined;

  function retryNow() {
    void portfolio.retryNow();
    void orders.retryNow();
    void instruments.retryNow();
  }

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <Logo />
        <CashSummary cash={portfolio.data && cashOf(portfolio.data)} />
        <UserSwitcher userId={userId} onChange={setUserId} />
      </header>

      {problem && <ConnectionBanner error={problem} dataFrom={dataFrom} onRetry={retryNow} />}

      <main className={`${styles.main} ${isOnline ? '' : styles.stale}`}>
        <PositionList positions={portfolio.data && securitiesOf(portfolio.data)} />
        <OrderList
          list={orders}
          cancellation={cancellation}
          instruments={instruments.data}
          isOnline={isOnline}
        />
      </main>
    </div>
  );
}
