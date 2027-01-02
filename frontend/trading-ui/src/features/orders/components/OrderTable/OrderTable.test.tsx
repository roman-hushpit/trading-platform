import { cleanup, render, screen, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import type { Order } from '../../api/orders';
import { OrderTable } from './OrderTable';

const buy: Order = {
  id: 'o-1',
  symbol: 'TEST',
  side: 'BUY',
  timeInForce: 'GTC',
  status: 'PARTIALLY_FILLED',
  limitPrice: 15_000,
  quantity: 1_000,
  filledQuantity: 250,
  heldAmount: 200_000,
  consumedAmount: 50_000,
  createdAt: '2027-01-01T10:00:00Z',
};
const sell: Order = { ...buy, side: 'SELL', heldAmount: 1_000, consumedAmount: 250 };

function renderRow(order: Order, instruments: Parameters<typeof OrderTable>[0]['instruments']) {
  render(
    <OrderTable
      orders={[order]}
      instruments={instruments}
      cancellations={new Map()}
      canCancel
      onCancel={vi.fn()}
    />,
  );
  return within(screen.getAllByRole('row')[1]!);
}

describe('OrderTable', () => {
  // Three scales that differ from each other, so a mixed-up scale cannot pass.
  const usd = { quoteCurrency: 'USD', priceScale: 2, quantityScale: 1 };
  const jpy = { quoteCurrency: 'JPY', priceScale: 0, quantityScale: 3 };

  it.each([
    ['USD', usd, '$150.00', '25.0 / 100.0', '$1,500.00', '75.0 sh'],
    ['JPY', jpy, '¥15,000', '0.250 / 1.000', '¥150,000', '0.750 sh'],
  ])(
    'takes the currency and scales from the instrument: %s',
    (_name, instrument, limit, filled, money, shares) => {
      const instruments = new Map([['TEST', instrument]]);

      const row = renderRow(buy, instruments);
      expect(row.getByText(limit)).toBeInTheDocument();
      expect(row.getByText(filled)).toBeInTheDocument();
      expect(row.getByText(money)).toBeInTheDocument();

      cleanup();
      expect(renderRow(sell, instruments).getByText(shares)).toBeInTheDocument();
    },
  );

  it.each([
    ['buy', buy],
    ['sell', sell],
  ])('shows no numbers of a %s order with an unknown instrument', (side, order) => {
    const row = renderRow(order, new Map());

    expect(row.getAllByText('n/a')).toHaveLength(3);
    expect(
      row.getByRole('button', { name: new RegExp(`^Cancel ${side} TEST from `) }),
    ).toBeEnabled();
  });

  it('still says that a closed order holds nothing when its instrument is unknown', () => {
    const row = renderRow({ ...buy, status: 'CANCELLED' }, new Map());

    expect(row.getAllByText('n/a')).toHaveLength(2);
    expect(row.getByText('–')).toBeInTheDocument();
  });
});
