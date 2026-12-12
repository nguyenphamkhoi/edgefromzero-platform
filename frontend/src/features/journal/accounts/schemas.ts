import { z } from 'zod';
import type { CreateTradingAccountRequest, TradingAccount, UpdateTradingAccountRequest } from './types';

/** The limits equal the API's (JRN-01 §3). */
export const LIMITS = { nameMax: 50, brokerMax: 50, offsetMin: -720, offsetMax: 840, offsetStep: 15 } as const;

/** At most 15 digits before the dot and 4 after it (`NUMERIC(19,4)`), never negative. */
const MONEY = /^\d{1,15}(\.\d{1,4})?$/;
const OFFSET_MESSAGE = 'Choose an offset from UTC-12:00 to UTC+14:00 in steps of 15 minutes.';

export const accountSchema = z.object({
  name: z.string().trim().min(1, 'Enter a name.').max(LIMITS.nameMax, `Use at most ${LIMITS.nameMax} characters.`),
  broker: z.string().trim().max(LIMITS.brokerMax, `Use at most ${LIMITS.brokerMax} characters.`),
  platform: z.enum(['MT5', 'OTHER']),
  kind: z.enum(['DEMO', 'LIVE']),
  currency: z
    .string()
    .trim()
    .toUpperCase()
    .regex(/^[A-Z]{3}$/, 'Enter a three-letter currency code, such as USD.'),
  serverUtcOffsetMinutes: z
    .number({ error: OFFSET_MESSAGE })
    .int(OFFSET_MESSAGE)
    .min(LIMITS.offsetMin, OFFSET_MESSAGE)
    .max(LIMITS.offsetMax, OFFSET_MESSAGE)
    .refine((value) => value % LIMITS.offsetStep === 0, OFFSET_MESSAGE),
  startingBalance: z
    .string()
    .trim()
    .regex(MONEY, 'Enter an amount of 0 or more with at most 4 decimals, such as 10000.00.'),
});

export type AccountFormValues = z.input<typeof accountSchema>;
export type AccountFormData = z.output<typeof accountSchema>;

export const EMPTY_ACCOUNT: AccountFormValues = {
  name: '',
  broker: '',
  platform: 'MT5',
  kind: 'DEMO',
  currency: 'USD',
  serverUtcOffsetMinutes: 0,
  startingBalance: '',
};

/** Every offset the API accepts, as select options (`UTC-12:00` … `UTC+14:00`). */
export function offsetValues(): number[] {
  const values: number[] = [];
  for (let minutes = LIMITS.offsetMin; minutes <= LIMITS.offsetMax; minutes += LIMITS.offsetStep) values.push(minutes);
  return values;
}

export function toFormValues(account: TradingAccount): AccountFormValues {
  return {
    name: account.name,
    broker: account.broker ?? '',
    platform: account.platform,
    kind: account.kind,
    currency: account.currency,
    serverUtcOffsetMinutes: account.serverUtcOffsetMinutes,
    startingBalance: account.startingBalance,
  };
}

/** A blank broker is `null`. */
export function toRequest(values: AccountFormData): CreateTradingAccountRequest {
  return {
    name: values.name,
    broker: values.broker === '' ? null : values.broker,
    platform: values.platform,
    kind: values.kind,
    currency: values.currency,
    serverUtcOffsetMinutes: values.serverUtcOffsetMinutes,
    startingBalance: values.startingBalance,
  };
}

/** The edit of a loaded account: its fields as they are, `archived` as given, and the loaded `version`. */
export function toUpdateRequest(account: TradingAccount, archived: boolean): UpdateTradingAccountRequest {
  return {
    name: account.name,
    broker: account.broker ?? null,
    platform: account.platform,
    kind: account.kind,
    currency: account.currency,
    serverUtcOffsetMinutes: account.serverUtcOffsetMinutes,
    startingBalance: account.startingBalance,
    archived,
    version: account.version,
  };
}
