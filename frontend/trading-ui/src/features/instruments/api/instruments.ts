import { z } from 'zod';
import { apiGet } from '@/lib/apiClient';

/** Mirrors the fields of InstrumentView.java that the UI needs. */
const instrumentSchema = z.object({
  symbol: z.string(),
  quantityScale: z.number().int(),
  quoteCurrency: z.string(),
  priceScale: z.number().int(),
});

const instrumentsSchema = z.array(instrumentSchema);

export type Instrument = z.infer<typeof instrumentSchema>;

/** Tradable instruments by symbol. The Map keeps the order of the server: sorted by symbol. */
export async function fetchInstruments(
  signal?: AbortSignal,
): Promise<ReadonlyMap<string, Instrument>> {
  const instruments = await apiGet('/api/instruments', { signal, schema: instrumentsSchema });
  return new Map(instruments.map((instrument) => [instrument.symbol, instrument]));
}
