import { useState } from 'react';
import { useInfiniteQuery, useQueryClient } from '@tanstack/react-query';
import { pollingOptions, problemOf, retryNow } from '@/lib/polling';
import { fetchOrders, type OrderFilter } from '../api/orders';

/** Loads the orders of a user page by page and keeps all loaded pages fresh. */
export function useOrders(userId: string) {
  const queryClient = useQueryClient();
  const [filter, setFilter] = useState<OrderFilter>('all');
  const queryKey = ['orders', userId, filter];

  const query = useInfiniteQuery({
    queryKey,
    queryFn: ({ pageParam, signal }) => fetchOrders(userId, filter, pageParam, signal),
    initialPageParam: null as string | null,
    // null means that there is no next page.
    getNextPageParam: (lastPage) => lastPage.nextCursor,
    // Forget a list as soon as it leaves the screen, so a filter always opens on its first page.
    gcTime: 0,
    ...pollingOptions,
  });

  return {
    /** undefined while the first page is loading. */
    orders: query.data?.pages.flatMap((page) => page.items),
    filter,
    setFilter,
    hasMore: query.hasNextPage,
    isLoadingMore: query.isFetchingNextPage,
    loadMore: () => void query.fetchNextPage(),
    receivedAt: query.data && query.dataUpdatedAt,
    problem: problemOf(query),
    retryNow: () => retryNow(queryClient, queryKey),
  };
}
