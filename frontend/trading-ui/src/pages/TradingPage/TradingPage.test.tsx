import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { TradingPage } from './TradingPage';
import { DEV_USERS } from '@/features/users';

function renderPage() {
  // A new client per test, so the cache of one test never leaks into another.
  render(
    <QueryClientProvider client={new QueryClient()}>
      <TradingPage />
    </QueryClientProvider>,
  );
}

/** No orders and no instruments; undefined for other requests. */
function emptyResponse(url: string): Response | undefined {
  if (url.startsWith('/api/orders')) {
    return Response.json({ items: [], nextCursor: null, hasMore: false });
  }
  return url === '/api/instruments' ? Response.json([]) : undefined;
}

function portfolioJson(userId: string, usd: number, aapl: number) {
  return {
    userId,
    positions: [
      { assetCode: 'USD', kind: 'CURRENCY', scale: 2, available: usd, held: 0, total: usd },
      { assetCode: 'AAPL', kind: 'SECURITY', scale: 0, available: aapl, held: 0, total: aapl },
    ],
  };
}

describe('TradingPage', () => {
  it('shows the balances of the selected user', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (url, init) => {
      const empty = emptyResponse(String(url));
      if (empty) {
        return empty;
      }
      const userId = new Headers(init?.headers).get('X-USER-ID') ?? '';
      const isFirst = userId === DEV_USERS[0].id;
      return Response.json(portfolioJson(userId, isFirst ? 10_000_000 : 5_000_000, 50));
    });
    renderPage();

    expect(await screen.findByText('$100,000.00')).toBeInTheDocument();
    expect(screen.getByText('50 shares')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'User 2' }));

    expect(await screen.findByText('$50,000.00')).toBeInTheDocument();
    expect(screen.queryByText('$100,000.00')).not.toBeInTheDocument();
  });

  it('shows a banner when the server is down and recovers after a retry', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValue(new Response(null, { status: 500 }));
    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent('Can’t reach the server');

    fetchSpy.mockImplementation(
      async (url) =>
        emptyResponse(String(url)) ?? Response.json(portfolioJson(DEV_USERS[0].id, 10_000_000, 50)),
    );
    fireEvent.click(screen.getByRole('button', { name: 'Retry now' }));

    expect(await screen.findByText('$100,000.00')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('shows the reason when the server refuses the request', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockImplementation(async () =>
        Response.json({ detail: 'Unauthorized access' }, { status: 401 }),
      );
    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent('Unauthorized access');
    // One request each for the balances, the orders and the instruments, no retries.
    expect(fetchSpy).toHaveBeenCalledTimes(3);
  });

  it('says that the response is unexpected and does not retry when the contract is broken', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockImplementation(async () => Response.json({ userId: DEV_USERS[0].id }));
    renderPage();

    const banner = await screen.findByRole('alert');
    expect(banner).toHaveTextContent('Unexpected response from the server');
    expect(banner).toHaveTextContent('/api/portfolio: unexpected positions');
    expect(banner).not.toHaveTextContent('Retrying');
    // One request each for the balances, the orders and the instruments, no retries.
    expect(fetchSpy).toHaveBeenCalledTimes(3);
  });
});
