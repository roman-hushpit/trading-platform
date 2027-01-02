import { describe, expect, it } from 'vitest';
import { formatMoney, formatQuantity, formatWhen } from './format';

describe('format', () => {
  it.each([
    [0, '$0.00'],
    [5, '$0.05'],
    [7_756_420, '$77,564.20'],
  ])('formats %i cents as %s', (cents, expected) => {
    expect(formatMoney(cents, 'USD', 2)).toBe(expected);
  });

  it('formats whole shares', () => {
    expect(formatQuantity(1200, 0)).toBe('1,200');
  });

  it('adds the day only to moments before today', () => {
    const now = new Date(2027, 0, 1, 15, 0).getTime();

    expect(formatWhen(new Date(2027, 0, 1, 9, 5).getTime(), now)).toBe('09:05');
    expect(formatWhen(new Date(2026, 11, 31, 14, 32).getTime(), now)).toBe('31 Dec, 14:32');
  });
});
