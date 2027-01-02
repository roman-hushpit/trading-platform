import { useMutation, useMutationState, useQueryClient } from '@tanstack/react-query';
import { ApiError, isRetryable } from '@/lib/apiClient';
import { fetchOrder, isLive, requestCancel } from '../api/orders';

const CHECK_INTERVAL_MS = 500;
const GIVE_UP_AFTER_MS = 10_000;
const MUTATION_KEY = ['cancelOrder'];

interface CancelRequest {
  userId: string;
  orderId: string;
}

/** The server accepted the cancel, but the matching worker has not reached it yet. */
class StillProcessingError extends Error {}

export interface Cancellation {
  isPending: boolean;
  error: Error | null;
}

/**
 * Cancels orders. 202 only means that the request is in the queue, so a cancellation stays pending
 * until the order is really closed. `onClosed` is called then: money or shares were released.
 */
export function useCancelOrder(userId: string, onClosed: () => void) {
  const queryClient = useQueryClient();

  const { mutate } = useMutation({
    mutationKey: MUTATION_KEY,
    mutationFn: async (request: CancelRequest) => {
      await requestCancel(request.userId, request.orderId);
      await waitUntilClosed(request);
    },
    // The user may have been switched meanwhile, so the ids come from the request, not from props.
    onSuccess: (_result, request) => {
      onClosed();
      // Returned on purpose: the row stays "Cancelling…" until the list shows the new status.
      return queryClient.invalidateQueries({ queryKey: ['orders', request.userId] });
    },
    onError: (error, request) => {
      if (error instanceof ApiError && error.isClientError) {
        // 409: the order was closed by something else, so what is on the screen is out of date.
        onClosed();
        void queryClient.invalidateQueries({ queryKey: ['orders', request.userId] });
      }
    },
    networkMode: 'always',
  });

  // Several orders can be cancelled at once; useMutation itself remembers only the last one.
  const attempts = useMutationState({
    filters: { mutationKey: MUTATION_KEY },
    select: ({ state }) => ({
      orderId: (state.variables as CancelRequest).orderId,
      isPending: state.status === 'pending',
      error: state.error,
    }),
  });

  return {
    /** The latest cancellation of every order, by order id. */
    cancellations: new Map<string, Cancellation>(attempts.map((a) => [a.orderId, a])),
    cancel: (orderId: string) => mutate({ userId, orderId }),
  };
}

async function waitUntilClosed({ userId, orderId }: CancelRequest): Promise<void> {
  const deadline = Date.now() + GIVE_UP_AFTER_MS;

  while (Date.now() < deadline) {
    try {
      if (!isLive(await fetchOrder(userId, orderId))) {
        return;
      }
    } catch (error) {
      // The cancel is already in the queue, so a lost connection is only a reason to ask again.
      if (!isRetryable(error as Error)) {
        throw error;
      }
    }
    await new Promise((resolve) => setTimeout(resolve, CHECK_INTERVAL_MS));
  }
  throw new StillProcessingError();
}

/** The text next to an order that is not cancelled. */
export function explain(error: Error): string {
  if (error instanceof StillProcessingError) {
    return 'Still processing. The list will update by itself.';
  }
  return isRetryable(error) ? 'Can’t reach the server. Try again.' : error.message;
}
