import { useQuery, useQueryClient } from '@tanstack/react-query';
import { isRetryable } from '@/lib/apiClient';
import { fetchPortfolio } from '../api/portfolio';

const POLL_INTERVAL_MS = 5_000;

/** Loads the portfolio of a user and keeps it fresh. */
export function usePortfolio(userId: string) {
  const queryClient = useQueryClient();
  // The cache key. A different user is a different entry, so balances never mix.
  const queryKey = ['portfolio', userId];

  const query = useQuery({
    queryKey,
    queryFn: ({ signal }) => fetchPortfolio(userId, signal),
    // Matching is asynchronous: balances change on the server without any action here.
    refetchInterval: (query) => (query.state.status === 'error' ? false : POLL_INTERVAL_MS),
    // Retry while the server is unreachable, but not when it refused or sent something unexpected.
    retry: (_failureCount, error) => isRetryable(error),
    retryDelay: POLL_INTERVAL_MS,
    // The dev backend is on localhost and works without internet.
    networkMode: 'always',
  });

  async function retryNow() {
    // refetch() alone would join the request that is still waiting for its retry delay.
    await queryClient.cancelQueries({ queryKey });
    await query.refetch();
  }

  return {
    portfolio: query.data,
    receivedAt: query.data && query.dataUpdatedAt,
    // failureReason is set while requests are being retried, error once retrying has stopped.
    problem: query.failureReason ?? query.error,
    retryNow,
  };
}
