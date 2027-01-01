import { z } from 'zod';
import { apiGet } from '@/lib/apiClient';

/** Mirrors PortfolioPosition.java. Amounts are integers in minor units. */
const positionSchema = z.object({
  assetCode: z.string(),
  kind: z.enum(['CURRENCY', 'SECURITY']),
  scale: z.number().int(),
  available: z.number().int(),
  held: z.number().int(),
  total: z.number().int(),
});

/** Mirrors PortfolioView.java. */
const portfolioSchema = z.object({
  userId: z.string(),
  positions: z.array(positionSchema),
});

export type Position = z.infer<typeof positionSchema>;
export type Portfolio = z.infer<typeof portfolioSchema>;

export function fetchPortfolio(userId: string, signal?: AbortSignal): Promise<Portfolio> {
  return apiGet('/api/portfolio', { userId, signal, schema: portfolioSchema });
}

const NO_CASH: Position = {
  assetCode: 'USD',
  kind: 'CURRENCY',
  scale: 2,
  available: 0,
  held: 0,
  total: 0,
};

/** USD is always shown, even when it is zero. */
export function cashOf(portfolio: Portfolio): Position {
  return portfolio.positions.find((position) => position.assetCode === 'USD') ?? NO_CASH;
}

/** An empty security account stays after a full sale or a rejected BUY, so it is hidden. */
export function securitiesOf(portfolio: Portfolio): Position[] {
  return portfolio.positions.filter(
    (position) => position.kind === 'SECURITY' && position.total > 0,
  );
}
