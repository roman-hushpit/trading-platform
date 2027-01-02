/**
 * Formats an amount in minor units: (7756420, 2) -> "$77,564.20".
 * The division is for display only; all calculations stay in integers.
 */
export function formatMoney(minorUnits: number, currency: string, scale: number): string {
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency,
    minimumFractionDigits: scale,
    maximumFractionDigits: scale,
  }).format(minorUnits / 10 ** scale);
}

/** Formats a number without a currency: shares (1200, 0) -> "1,200", a price (25150, 2) -> "251.50". */
export function formatQuantity(minorUnits: number, scale: number): string {
  return new Intl.NumberFormat('en-US', {
    minimumFractionDigits: scale,
    maximumFractionDigits: scale,
  }).format(minorUnits / 10 ** scale);
}

/** Formats a timestamp in local time: "14:32". */
export function formatTime(timestamp: number): string {
  return new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' }).format(timestamp);
}

/** Formats a past moment: "14:32" if it was today, otherwise "31 Dec, 14:32". */
export function formatWhen(timestamp: number, now: number = Date.now()): string {
  const isToday = new Date(timestamp).toDateString() === new Date(now).toDateString();
  if (isToday) {
    return formatTime(timestamp);
  }
  const day = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short' });
  return `${day.format(timestamp)}, ${formatTime(timestamp)}`;
}
