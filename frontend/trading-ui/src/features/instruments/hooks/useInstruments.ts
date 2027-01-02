import { useQuery, useQueryClient } from '@tanstack/react-query';
import { problemOf, retryNow, retryOptions } from '@/lib/polling';
import { fetchInstruments, type Instrument } from '../api/instruments';

const ONE_HOUR_MS = 60 * 60 * 1_000;
// No user in the key: instruments are the same for everyone.
const QUERY_KEY = ['instruments'];
const NONE: ReadonlyMap<string, Instrument> = new Map();

/** Loads the tradable instruments. They rarely change, so they are cached instead of polled. */
export function useInstruments() {
  const queryClient = useQueryClient();

  const query = useQuery({
    queryKey: QUERY_KEY,
    queryFn: ({ signal }) => fetchInstruments(signal),
    // Fresh for an hour. After that the next return to the tab loads them again in the background.
    staleTime: ONE_HOUR_MS,
    ...retryOptions,
  });

  // A failed refresh is not a problem: the instruments loaded before are still good.
  const problem = query.data ? null : problemOf(query);

  return {
    /** By symbol. undefined while the first response is loading, empty if it has failed. */
    data: query.data ?? (problem ? NONE : undefined),
    problem,
    retryNow: () => retryNow(queryClient, QUERY_KEY),
  };
}
