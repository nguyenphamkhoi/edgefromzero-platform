import { z } from 'zod';
import type { Instrument, InstrumentRequest } from './types';

/** The limits equal the API's (JRN-01 §3). */
export const LIMITS = { symbolMax: 20, digitsMax: 8 } as const;

const SYMBOL = /^[A-Za-z0-9._-]{1,20}$/;
/** `NUMERIC(20,8)`: at most 12 digits before the dot and 8 after it. */
const PRICE = /^\d{1,12}(\.\d{1,8})?$/;
/** `NUMERIC(19,4)`: at most 15 digits before the dot and 4 after it. */
const MONEY = /^\d{1,15}(\.\d{1,4})?$/;
const POSITIVE = (value: string) => /[1-9]/.test(value);

function positiveDecimal(pattern: RegExp, decimals: number) {
  const message = `Enter a number greater than 0 with at most ${decimals} decimals.`;
  return z.string().trim().regex(pattern, message).refine(POSITIVE, message);
}

export const instrumentSchema = z.object({
  symbol: z.string().trim().regex(SYMBOL, `Use 1 to ${LIMITS.symbolMax} letters, digits, dots, underscores or dashes.`),
  contractSize: positiveDecimal(PRICE, 8),
  tickSize: positiveDecimal(PRICE, 8),
  tickValue: positiveDecimal(MONEY, 4),
  digits: z
    .number({ error: 'Enter a whole number from 0 to 8.' })
    .int('Enter a whole number from 0 to 8.')
    .min(0, 'Enter a whole number from 0 to 8.')
    .max(LIMITS.digitsMax, 'Enter a whole number from 0 to 8.'),
  quoteCurrency: z
    .string()
    .trim()
    .toUpperCase()
    .regex(/^[A-Z]{3}$/, 'Enter a three-letter currency code, such as USD.'),
});

export type InstrumentFormValues = z.input<typeof instrumentSchema>;
export type InstrumentFormData = z.output<typeof instrumentSchema>;

export const EMPTY_INSTRUMENT: InstrumentFormValues = {
  symbol: '',
  contractSize: '',
  tickSize: '',
  tickValue: '',
  digits: 2,
  quoteCurrency: 'USD',
};

export function toFormValues(instrument: Instrument): InstrumentFormValues {
  return {
    symbol: instrument.symbol,
    contractSize: instrument.contractSize,
    tickSize: instrument.tickSize,
    tickValue: instrument.tickValue,
    digits: instrument.digits,
    quoteCurrency: instrument.quoteCurrency,
  };
}

export function toRequest(values: InstrumentFormData): InstrumentRequest {
  return { ...values };
}
