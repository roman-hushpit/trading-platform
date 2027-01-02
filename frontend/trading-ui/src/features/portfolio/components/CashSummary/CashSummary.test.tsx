import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { CashSummary } from './CashSummary';

const usd = {
  assetCode: 'USD',
  kind: 'CURRENCY',
  scale: 2,
  available: 75_00,
  held: 25_00,
  total: 100_00,
} as const;

describe('CashSummary', () => {
  it('shows every currency with its own code and scale', () => {
    const jpy = { ...usd, assetCode: 'JPY', scale: 0, available: 9_000, held: 0, total: 9_000 };

    render(<CashSummary cash={[usd, jpy]} />);

    expect(screen.getByText('$75.00')).toBeInTheDocument();
    expect(screen.getByText('¥9,000')).toBeInTheDocument();
  });

  it('says that there is no cash when the user has no currency account', () => {
    render(<CashSummary cash={[]} />);

    expect(screen.getByText('No cash yet')).toBeInTheDocument();
  });
});
