import { describe, expect, it } from 'vitest';
import { cashOf, securitiesOf, type Position } from './portfolio';

function position(kind: Position['kind'], assetCode: string, total: number): Position {
  return {
    assetCode,
    kind,
    scale: kind === 'CURRENCY' ? 2 : 0,
    available: total,
    held: 0,
    total,
  };
}

const portfolio = {
  userId: 'u',
  positions: [
    position('CURRENCY', 'EUR', 0),
    position('CURRENCY', 'USD', 100),
    position('SECURITY', 'AAPL', 50),
    position('SECURITY', 'MSFT', 0),
  ],
};

describe('portfolio', () => {
  it('keeps every currency, even an empty one', () => {
    expect(cashOf(portfolio).map((p) => p.assetCode)).toEqual(['EUR', 'USD']);
  });

  it('keeps only securities that the user owns', () => {
    expect(securitiesOf(portfolio).map((p) => p.assetCode)).toEqual(['AAPL']);
  });
});
