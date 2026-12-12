import { toWallInput } from '../trades/schemas';
import { TIMEFRAMES } from '../trades/types';
import type { ChartReadValue, ChartReadingFields } from './types';

/** The names of the values a chart reading may hold. */
export type ReadingKey = keyof ChartReadingFields;

/** One form field a reading fills: the text it gets and the value read. */
export interface ReadingFill<F extends string> {
  field: F;
  value: string;
  read: ChartReadValue;
}

export interface ReadingContext {
  /** The profile's time zone: a read time is shown as its clock reading there. */
  timeZone: string;
  /** The member's Instruments: a read symbol becomes the id of the one with that symbol. */
  instruments: readonly { id: string; symbol: string }[];
}

/** What "Read from image" says when the server has no chart reader (`CHART_READER=none`). */
export const READER_UNAVAILABLE = 'Chart reader not available on this server';

const PRICE = /^\d{1,12}(\.\d{1,8})?$/;

/** The form value of a read value; null when the form has none for it (a symbol of no Instrument, an odd value). */
export function formValueOf(key: ReadingKey, read: ChartReadValue, context: ReadingContext): string | null {
  switch (key) {
    case 'symbol': {
      const symbol = read.value.toUpperCase();
      return context.instruments.find((instrument) => instrument.symbol.toUpperCase() === symbol)?.id ?? null;
    }
    case 'timeframe':
      return (TIMEFRAMES as readonly string[]).includes(read.value) ? read.value : null;
    case 'direction':
      return read.value === 'LONG' || read.value === 'SHORT' ? read.value : null;
    case 'time':
      return Number.isNaN(Date.parse(read.value)) ? null : toWallInput(read.value, context.timeZone);
    default:
      return PRICE.test(read.value) ? read.value : null;
  }
}

/**
 * ADR 0019, JRN-07: what a reading fills. `targets` names the form field each read value may fill; a field is filled
 * only when `isEmpty` says it holds nothing, so a value the member had is never replaced.
 */
export function readingFills<F extends string>(
  fields: ChartReadingFields,
  targets: Partial<Record<ReadingKey, F>>,
  isEmpty: (field: F) => boolean,
  context: ReadingContext,
): ReadingFill<F>[] {
  const fills: ReadingFill<F>[] = [];
  for (const key of Object.keys(targets) as ReadingKey[]) {
    const field = targets[key];
    const read = fields[key];
    if (field === undefined || read === undefined || !isEmpty(field)) continue;
    const value = formValueOf(key, read, context);
    if (value !== null) fills.push({ field, value, read });
  }
  return fills;
}

/** The line shown after a reading: how many empty fields it filled. */
export function readingSummary(filled: number): string {
  if (filled === 0) return 'Nothing was read for an empty field.';
  return `${filled} empty field${filled === 1 ? '' : 's'} filled from the image: confirm each before saving.`;
}
