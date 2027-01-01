import { describe, expect, it } from 'vitest';
import { cashOf, securitiesOf, type Position } from './portfolio';

function position(assetCode: string, total: number): Position {
  const isUsd = assetCode === 'USD';
  return {
    assetCode,
    kind: isUsd ? 'CURRENCY' : 'SECURITY',
    scale: isUsd ? 2 : 0,
    available: total,
    held: 0,
    total,
  };
}

describe('portfolio', () => {
  it('shows zero cash when the user has no USD account', () => {
    expect(cashOf({ userId: 'u', positions: [] })).toMatchObject({ assetCode: 'USD', total: 0 });
  });

  it('keeps only securities that the user owns', () => {
    const positions = [position('USD', 100), position('AAPL', 50), position('MSFT', 0)];

    const codes = securitiesOf({ userId: 'u', positions }).map((p) => p.assetCode);

    expect(codes).toEqual(['AAPL']);
  });
});
