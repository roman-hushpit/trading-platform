import { describe, expect, it } from 'vitest';
import { formatQuantity, formatMoney } from './format';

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
});
