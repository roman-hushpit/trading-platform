import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { TradingPage } from './TradingPage';
import { DEV_USERS } from '@/features/users';
import { fakeBackend } from '@/test/fakeBackend';

const USER = DEV_USERS[0].id;

function renderPage() {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <TradingPage />
    </QueryClientProvider>,
  );
}

const rows = () => screen.findAllByRole('row').then((all) => all.slice(1));
const click = (name: string | RegExp) => fireEvent.click(screen.getByRole('button', { name }));

describe('TradingPage orders', () => {
  it('keeps an order in "Cancelling…" until it is really closed, then updates the balances', async () => {
    const backend = fakeBackend();
    backend.orders = [{ id: 'o-1', status: 'OPEN' }];
    backend.held[USER] = 151_000;
    renderPage();
    await screen.findByText('Open');
    expect(screen.getByText('$98,490.00')).toBeInTheDocument();

    click(/^Cancel buy 10 AAPL/);
    click('Yes, cancel');

    // 202 is not "cancelled": the order is still live on the server.
    expect(await screen.findByText('Cancelling…')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Cancel buy/ })).not.toBeInTheDocument();

    backend.orders = [{ id: 'o-1', status: 'CANCELLED' }];
    backend.held[USER] = 0;

    expect(await screen.findByText('Cancelled', {}, { timeout: 2_000 })).toBeInTheDocument();
    expect(await screen.findByText('$100,000.00')).toBeInTheDocument();
    expect(backend.requests.filter((r) => r.startsWith('DELETE'))).toEqual([
      'DELETE /api/orders/o-1',
    ]);
  });

  it('explains a refused cancel and shows the real status', async () => {
    const backend = fakeBackend();
    backend.orders = [{ id: 'o-1', status: 'OPEN' }];
    backend.onCancel = () => {
      backend.orders = [{ id: 'o-1', status: 'FILLED', filledQuantity: 10 }];
      return Response.json({ detail: 'Order is already filled' }, { status: 409 });
    };
    renderPage();
    await screen.findByText('Open');

    click(/^Cancel buy/);
    click('Yes, cancel');

    expect(await screen.findByText('Order is already filled')).toBeInTheDocument();
    expect(await screen.findByText('Filled', { selector: 'span' })).toBeInTheDocument();
  });

  it('returns the button when the cancel did not reach the server', async () => {
    const backend = fakeBackend();
    backend.orders = [{ id: 'o-1', status: 'OPEN' }];
    backend.onCancel = () => new Response(null, { status: 500 });
    renderPage();
    await screen.findByText('Open');

    click(/^Cancel buy/);
    click('Yes, cancel');

    expect(await screen.findByText('Can’t reach the server. Try again.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /^Cancel buy/ })).toBeEnabled();

    // Something else closes the order: there is nothing to try again.
    backend.orders = [{ id: 'o-1', status: 'CANCELLED' }];
    fireEvent(window, new Event('visibilitychange'));

    expect(await screen.findByText('Cancelled')).toBeInTheDocument();
    expect(screen.queryByText(/Try again/)).not.toBeInTheDocument();
  });

  it('disables cancelling while the server is down', async () => {
    const backend = fakeBackend();
    backend.orders = [{ id: 'o-1', status: 'OPEN' }];
    renderPage();
    await screen.findByText('Open');
    expect(screen.getByRole('button', { name: /^Cancel buy/ })).toBeEnabled();

    backend.isDown = true;
    // Returning to the tab refetches at once, so the test does not wait for the next poll.
    fireEvent(window, new Event('visibilitychange'));

    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /^Cancel buy/ })).toBeDisabled();
  });

  it('filters on the server and has its own text for every empty list', async () => {
    const backend = fakeBackend();
    backend.orders = [
      { id: 'o-2', status: 'REJECTED', symbol: 'MSFT' },
      { id: 'o-1', status: 'FILLED', symbol: 'NVDA', filledQuantity: 10 },
    ];
    renderPage();
    expect(await rows()).toHaveLength(2);

    click('Active');

    expect(await screen.findByText('No active orders')).toBeInTheDocument();
    expect(backend.requests).toContain(
      'GET /api/orders?limit=20&statuses=ACCEPTED%2COPEN%2CPARTIALLY_FILLED',
    );
  });

  it('loads the next page, and starts from the first one after a filter change', async () => {
    const backend = fakeBackend();
    backend.orders = Array.from({ length: 25 }, (_, i) => ({ id: `o-${25 - i}`, status: 'OPEN' }));
    renderPage();
    expect(await rows()).toHaveLength(20);

    click('Load more');
    await waitFor(async () => expect(await rows()).toHaveLength(25));
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();

    click('Closed');
    await screen.findByText('No closed orders');
    click('All');
    expect(await rows()).toHaveLength(20);
  });

  it('shows the filled part and what is still on hold', async () => {
    const backend = fakeBackend();
    backend.orders = [{ id: 'o-1', status: 'PARTIALLY_FILLED', filledQuantity: 4 }];
    renderPage();

    const [row] = await rows();

    expect(within(row!).getByText('4 / 10')).toBeInTheDocument();
    expect(within(row!).getByText('$906.00')).toBeInTheDocument();
    expect(within(row!).getByText('Part filled')).toBeInTheDocument();
  });
});
