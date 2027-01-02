import type { QueryClient, QueryKey } from '@tanstack/react-query';
import { isRetryable } from './apiClient';

const POLL_INTERVAL_MS = 5_000;

/** What every query does when a request fails. Spread them into useQuery. */
export const retryOptions = {
  // Retry while the server is unreachable, but not when it refused or sent something unexpected.
  retry: (_failureCount: number, error: Error) => isRetryable(error),
  retryDelay: POLL_INTERVAL_MS,
  // The dev backend is on localhost and works without internet.
  networkMode: 'always' as const,
};

/** Options of every query that shows live data. Spread them into useQuery or useInfiniteQuery. */
export const pollingOptions = {
  ...retryOptions,
  // Matching is asynchronous: data changes on the server without any action here.
  refetchInterval: (query: { state: { status: string } }) =>
    query.state.status === 'error' ? (false as const) : POLL_INTERVAL_MS,
};

/** What is wrong right now: failureReason while requests are retried, error once retrying stopped. */
export function problemOf(query: { failureReason: Error | null; error: Error | null }) {
  return query.failureReason ?? query.error;
}

/** Asks the server at once instead of waiting for the next retry. */
export async function retryNow(queryClient: QueryClient, queryKey: QueryKey): Promise<void> {
  // A refetch alone would join the request that is still waiting for its retry delay.
  await queryClient.cancelQueries({ queryKey, exact: true });
  await queryClient.refetchQueries({ queryKey, exact: true });
}
