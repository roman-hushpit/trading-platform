import { useQuery, useQueryClient } from '@tanstack/react-query';
import { pollingOptions, problemOf, retryNow } from '@/lib/polling';
import { fetchPortfolio } from '../api/portfolio';

/** Loads the portfolio of a user and keeps it fresh. */
export function usePortfolio(userId: string) {
  const queryClient = useQueryClient();
  // The cache key. A different user is a different entry, so balances never mix.
  const queryKey = ['portfolio', userId];

  const query = useQuery({
    queryKey,
    queryFn: ({ signal }) => fetchPortfolio(userId, signal),
    ...pollingOptions,
  });

  return {
    /** undefined while the first response is loading. */
    data: query.data,
    receivedAt: query.data && query.dataUpdatedAt,
    problem: problemOf(query),
    retryNow: () => retryNow(queryClient, queryKey),
    /** Call it when something outside has changed the balances. */
    refresh: () => queryClient.invalidateQueries({ queryKey }),
  };
}
