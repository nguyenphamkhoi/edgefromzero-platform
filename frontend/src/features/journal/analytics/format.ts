/** The dash a figure shows while it is undefined (no Trades, no losses, no R). */
export const NONE = '—';

/** A 4-decimal string with `digits` decimals for display; the dash when null. */
export function fixed(value: string | null | undefined, digits = 2): string {
  return value === null || value === undefined ? NONE : Number(value).toFixed(digits);
}

/** A ratio such as `0.5455` as a percentage (`54.55%`); the dash when null. */
export function percent(value: string | null | undefined): string {
  return value === null || value === undefined ? NONE : `${(Number(value) * 100).toFixed(2)}%`;
}

/** An R figure (`0.32 R`); the dash when null. */
export function rValue(value: string | null | undefined): string {
  return value === null || value === undefined ? NONE : `${fixed(value)} R`;
}

/**
 * A money figure in the Trades' currency; "Mixed currencies" when the accounts differ (the server sends no money then),
 * the dash when there is nothing to show.
 */
export function money(value: string | null | undefined, currency: string | null | undefined, mixed: boolean): string {
  if (value !== null && value !== undefined) return `${fixed(value)}${currency ? ` ${currency}` : ''}`;
  return mixed ? 'Mixed currencies' : NONE;
}
