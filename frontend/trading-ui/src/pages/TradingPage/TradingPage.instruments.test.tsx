import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { TradingPage } from './TradingPage';
import { fakeBackend } from '@/test/fakeBackend';

function renderPage() {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <TradingPage />
    </QueryClientProvider>,
  );
}

function backendWithOrder(symbol = 'AAPL') {
  const backend = fakeBackend();
  backend.orders = [{ id: 'o-1', status: 'OPEN', symbol }];
  return backend;
}

const cancelButton = () => screen.getByRole('button', { name: /^Cancel buy/ });

describe('TradingPage instruments', () => {
  afterEach(() => vi.useRealTimers());

  it('shows the orders only when the instruments are there', async () => {
    const backend = backendWithOrder();
    const answer = backend.onInstruments();
    let respond = () => {};
    backend.onInstruments = () =>
      new Promise((resolve) => {
        respond = () => resolve(answer);
      });
    renderPage();

    // The balances have arrived, so the rest of the page does not wait.
    await screen.findByText('50 shares');
    await waitFor(() => expect(backend.requests).toContain('GET /api/orders?limit=20'));
    expect(screen.getByRole('region', { name: 'My orders' })).toHaveAttribute('aria-busy', 'true');
    expect(screen.queryByRole('table')).not.toBeInTheDocument();

    respond();

    expect(await screen.findByText('$150.00')).toBeInTheDocument();
  });

  it('keeps the orders and cancelling when only the instruments fail, and recovers', async () => {
    const backend = backendWithOrder();
    const working = backend.onInstruments;
    backend.onInstruments = () => new Response(null, { status: 500 });
    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent('Can’t reach the server');
    // The balances and orders are live, so nothing is "from" an earlier time.
    expect(screen.getByRole('alert')).not.toHaveTextContent('You are seeing data from');
    expect(await screen.findAllByText('n/a')).toHaveLength(3);
    expect(cancelButton()).toBeEnabled();

    backend.onInstruments = working;
    fireEvent.click(screen.getByRole('button', { name: 'Retry now' }));

    expect(await screen.findByText('$150.00')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('marks only the order whose symbol is not in the list', async () => {
    const backend = backendWithOrder('GONE');
    backend.orders.push({ id: 'o-0', status: 'OPEN', symbol: 'AAPL' });
    renderPage();

    expect(await screen.findByText('$150.00')).toBeInTheDocument();
    expect(screen.getAllByText('n/a')).toHaveLength(3);
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('does not poll the instruments, loads them once for all users and refreshes after an hour', async () => {
    vi.useFakeTimers();
    const backend = backendWithOrder();
    const count = (path: string) =>
      backend.requests.filter((request) => request.startsWith(`GET ${path}`)).length;
    renderPage();

    await act(() => vi.advanceTimersByTimeAsync(20_000));
    fireEvent.click(screen.getByRole('button', { name: 'User 2' }));
    fireEvent(window, new Event('visibilitychange'));
    await act(() => vi.advanceTimersByTimeAsync(1_000));

    expect(count('/api/orders')).toBeGreaterThan(4);
    expect(count('/api/instruments')).toBe(1);

    await act(() => vi.advanceTimersByTimeAsync(60 * 60 * 1_000));
    expect(count('/api/instruments')).toBe(1);

    // A failed refresh keeps the instruments that are already there.
    backend.onInstruments = () => new Response(null, { status: 500 });
    fireEvent(window, new Event('visibilitychange'));
    await act(() => vi.advanceTimersByTimeAsync(1_000));

    expect(count('/api/instruments')).toBe(2);
    expect(screen.getByText('$150.00')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });
});
