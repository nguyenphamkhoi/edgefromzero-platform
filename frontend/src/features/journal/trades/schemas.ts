import { z } from 'zod';
import { fromWallTime, toWallTime } from '../../../shared/time/zonedTime';
import type {
  CreateTradeRequest,
  Direction,
  OpenTradeRequest,
  Stage,
  Timeframe,
  Trade,
  TradeExitRequest,
  UpdateTradeRequest,
} from './types';

/** The limits equal the API's (JRN-02 §3): the server also checks a price against the Instrument's digits. */
export const LIMITS = { tagsMax: 10, tagMax: 30, exitsMax: 50 } as const;

const PRICE = /^\d{1,12}(\.\d{1,8})?$/;
const SIZE = /^\d{1,10}(\.\d{1,4})?$/;
const MONEY = /^-?\d{1,15}(\.\d{1,4})?$/;
const TAG = /^[a-z0-9-]{1,30}$/;
/** A time typed in the profile's time zone, as a `datetime-local` input gives it. */
const WALL_TIME = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/;

const PRICE_MESSAGE = 'Enter a price above 0, such as 2034.55.';
const SIZE_MESSAGE = 'Enter a size above 0 with at most 4 decimals, such as 0.5.';
const MONEY_MESSAGE = 'Enter an amount with at most 4 decimals, such as -3.50.';
const TIME_MESSAGE = 'Enter a date and time.';

/** A size as whole ten-thousandths, so sums are exact (sizes have at most 4 decimals). */
export function sizeUnits(value: string): bigint {
  const [whole = '0', fraction = ''] = value.trim().split('.');
  return BigInt(whole) * 10000n + BigInt(`${fraction}0000`.slice(0, 4));
}

/** `12500` ten-thousandths → `1.25`. */
export function formatUnits(units: bigint): string {
  const whole = units / 10000n;
  const fraction = (units % 10000n).toString().padStart(4, '0').replace(/0+$/, '');
  return fraction ? `${whole}.${fraction}` : `${whole}`;
}

const isPositiveSize = (value: string) => SIZE.test(value) && sizeUnits(value) > 0n;
const isPositivePrice = (value: string) => PRICE.test(value) && /[1-9]/.test(value);

/** The sum of the exits' sizes that are well-formed, in ten-thousandths. */
export function exitsTotal(exits: readonly { size: string }[]): bigint {
  return exits.reduce((sum, exit) => (isPositiveSize(exit.size) ? sum + sizeUnits(exit.size) : sum), 0n);
}

/** Lower-cases, splits on commas and spaces, drops duplicates. */
export function parseTags(value: string): string[] {
  return [
    ...new Set(
      value
        .toLowerCase()
        .split(/[\s,]+/)
        .filter((tag) => tag !== ''),
    ),
  ];
}

const exitSchema = z.object({
  exitedAt: z.string().trim().regex(WALL_TIME, TIME_MESSAGE),
  price: z.string().trim().refine(isPositivePrice, PRICE_MESSAGE),
  size: z.string().trim().refine(isPositiveSize, SIZE_MESSAGE),
  result: z
    .string()
    .trim()
    .refine((value) => value === '' || MONEY.test(value), MONEY_MESSAGE),
});

export const exitsSchema = z.array(exitSchema).max(LIMITS.exitsMax, `A trade has at most ${LIMITS.exitsMax} exits.`);

export const tradeSchema = z
  .object({
    stage: z.enum(['PLANNED', 'OPEN', 'CLOSED']),
    accountId: z.string().min(1, 'Choose an account.'),
    instrumentId: z.string().min(1, 'Choose an instrument.'),
    setupId: z.string(),
    direction: z.enum(['LONG', 'SHORT']),
    timeframe: z.union([z.literal(''), z.enum(['M1', 'M5', 'M15', 'M30', 'H1', 'H4', 'D1', 'W1', 'MN1'])]),
    plannedEntry: z.string().trim(),
    plannedSl: z.string().trim(),
    plannedTp: z.string().trim(),
    plannedSize: z.string().trim(),
    openedAt: z.string().trim(),
    entryPrice: z.string().trim(),
    size: z.string().trim(),
    initialSl: z.string().trim(),
    initialTp: z.string().trim(),
    finalSl: z.string().trim(),
    finalTp: z.string().trim(),
    commission: z.string().trim().regex(MONEY, MONEY_MESSAGE),
    swap: z.string().trim().regex(MONEY, MONEY_MESSAGE),
    tags: z.string(),
    exits: exitsSchema,
  })
  .superRefine((values, ctx) => {
    const price = (field: keyof typeof values, required: boolean) => {
      const value = values[field] as string;
      if (value === '' ? required : !isPositivePrice(value)) {
        ctx.addIssue({ code: 'custom', path: [field], message: PRICE_MESSAGE });
      }
    };
    const size = (field: 'plannedSize' | 'size', required: boolean) => {
      const value = values[field];
      if (value === '' ? required : !isPositiveSize(value)) {
        ctx.addIssue({ code: 'custom', path: [field], message: SIZE_MESSAGE });
      }
    };
    const planned = values.stage === 'PLANNED';
    price('plannedEntry', planned);
    price('plannedSl', planned);
    price('plannedTp', false);
    size('plannedSize', planned);
    if (!planned) {
      if (!WALL_TIME.test(values.openedAt)) ctx.addIssue({ code: 'custom', path: ['openedAt'], message: TIME_MESSAGE });
      price('entryPrice', true);
      size('size', true);
      price('initialSl', false);
      price('initialTp', false);
      price('finalSl', false);
      price('finalTp', false);
      if (isPositiveSize(values.size)) {
        const total = exitsTotal(values.exits);
        const tradeSize = sizeUnits(values.size);
        if (total > tradeSize) {
          ctx.addIssue({
            code: 'custom',
            path: ['exits', 'root'],
            message: `The exits add up to ${formatUnits(total)}, more than the trade's size of ${values.size}.`,
          });
        } else if (values.stage === 'CLOSED' && total !== tradeSize) {
          ctx.addIssue({
            code: 'custom',
            path: ['exits', 'root'],
            message: `A closed trade needs exits that add up to its size of ${values.size}.`,
          });
        }
      }
    }
    const tags = parseTags(values.tags);
    if (tags.length > LIMITS.tagsMax) {
      ctx.addIssue({ code: 'custom', path: ['tags'], message: `Use at most ${LIMITS.tagsMax} tags.` });
    } else if (!tags.every((tag) => TAG.test(tag))) {
      ctx.addIssue({
        code: 'custom',
        path: ['tags'],
        message: 'A tag is 1 to 30 letters, digits or dashes; separate tags with commas.',
      });
    }
  });

export type TradeFormValues = z.input<typeof tradeSchema>;
export type ExitFormValues = TradeFormValues['exits'][number];

export const EMPTY_EXIT: ExitFormValues = { exitedAt: '', price: '', size: '', result: '' };

export function emptyTrade(stage: Stage = 'OPEN'): TradeFormValues {
  return {
    stage,
    accountId: '',
    instrumentId: '',
    setupId: '',
    direction: 'LONG',
    timeframe: '',
    plannedEntry: '',
    plannedSl: '',
    plannedTp: '',
    plannedSize: '',
    openedAt: '',
    entryPrice: '',
    size: '',
    initialSl: '',
    initialTp: '',
    finalSl: '',
    finalTp: '',
    commission: '0',
    swap: '0',
    tags: '',
    exits: [],
  };
}

const pad = (value: number) => String(value).padStart(2, '0');

/** An instant as the `datetime-local` value of its clock reading in `timeZone`. */
export function toWallInput(iso: string, timeZone: string): string {
  const wall = toWallTime(new Date(iso), timeZone);
  return `${wall.getFullYear()}-${pad(wall.getMonth() + 1)}-${pad(wall.getDate())}T${pad(wall.getHours())}:${pad(wall.getMinutes())}`;
}

/** A `datetime-local` value read in `timeZone` as an ISO instant. */
export function fromWallInput(value: string, timeZone: string): string {
  const [date = '', time = ''] = value.split('T');
  const [year = 0, month = 1, day = 1] = date.split('-').map(Number);
  const [hour = 0, minute = 0, second = 0] = time.split(':').map(Number);
  return fromWallTime(new Date(year, month - 1, day, hour, minute, second), timeZone).toISOString();
}

const orNull = (value: string) => (value === '' ? null : value);

/** The Exits of the form as the API takes them; `result` only when typed. */
export function toExitRequests(exits: readonly ExitFormValues[], timeZone: string): TradeExitRequest[] {
  return exits.map((exit) => ({
    exitedAt: fromWallInput(exit.exitedAt, timeZone),
    price: exit.price,
    size: exit.size,
    result: orNull(exit.result),
  }));
}

/** The fields both a create and an edit send; the execution fields only for a trade with an entry. */
function fields(values: TradeFormValues, timeZone: string) {
  const entered = values.stage !== 'PLANNED';
  const planned =
    values.plannedEntry || values.plannedSl || values.plannedTp || values.plannedSize
      ? {
          entry: orNull(values.plannedEntry),
          sl: orNull(values.plannedSl),
          tp: orNull(values.plannedTp),
          size: orNull(values.plannedSize),
        }
      : null;
  return {
    accountId: values.accountId,
    instrumentId: values.instrumentId,
    setupId: orNull(values.setupId),
    direction: values.direction as Direction,
    timeframe: values.timeframe === '' ? null : (values.timeframe as Timeframe),
    planned,
    openedAt: entered ? fromWallInput(values.openedAt, timeZone) : null,
    entryPrice: entered ? values.entryPrice : null,
    size: entered ? values.size : null,
    initialSl: entered ? orNull(values.initialSl) : null,
    initialTp: entered ? orNull(values.initialTp) : null,
    finalSl: entered ? orNull(values.finalSl) : null,
    finalTp: entered ? orNull(values.finalTp) : null,
    commission: values.commission,
    swap: values.swap,
    tags: parseTags(values.tags),
  };
}

export function toCreateRequest(values: TradeFormValues, timeZone: string): CreateTradeRequest {
  return {
    ...fields(values, timeZone),
    status: values.stage,
    exits: values.stage === 'PLANNED' ? [] : toExitRequests(values.exits, timeZone),
  };
}

export function toUpdateRequest(values: TradeFormValues, timeZone: string, version: number): UpdateTradeRequest {
  return { ...fields(values, timeZone), version };
}

/** The edit form of a loaded Trade: its stage is Planned for a planned or cancelled Trade, Open otherwise. */
export function toFormValues(trade: Trade, timeZone: string): TradeFormValues {
  return {
    stage: trade.status === 'PLANNED' || trade.status === 'CANCELLED' ? 'PLANNED' : 'OPEN',
    accountId: trade.accountId,
    instrumentId: trade.instrumentId,
    setupId: trade.setupId ?? '',
    direction: trade.direction,
    timeframe: trade.timeframe ?? '',
    plannedEntry: trade.planned.entry ?? '',
    plannedSl: trade.planned.sl ?? '',
    plannedTp: trade.planned.tp ?? '',
    plannedSize: trade.planned.size ?? '',
    openedAt: trade.openedAt ? toWallInput(trade.openedAt, timeZone) : '',
    entryPrice: trade.entryPrice ?? '',
    size: trade.size ?? '',
    initialSl: trade.initialSl ?? '',
    initialTp: trade.initialTp ?? '',
    finalSl: trade.finalSl ?? '',
    finalTp: trade.finalTp ?? '',
    commission: trade.commission,
    swap: trade.swap,
    tags: trade.tags.join(', '),
    exits: [],
  };
}

/** The Exits of a loaded Trade in the exits editor; a computed result stays blank so it is computed again. */
export function toExitFormValues(trade: Trade, timeZone: string): ExitFormValues[] {
  return trade.exits.map((exit) => ({
    exitedAt: toWallInput(exit.exitedAt, timeZone),
    price: exit.price,
    size: exit.size,
    result: exit.resultEntered ? exit.result : '',
  }));
}

export const openSchema = z.object({
  openedAt: z.string().trim().regex(WALL_TIME, TIME_MESSAGE),
  entryPrice: z.string().trim().refine(isPositivePrice, PRICE_MESSAGE),
  size: z.string().trim().refine(isPositiveSize, SIZE_MESSAGE),
  initialSl: z
    .string()
    .trim()
    .refine((value) => value === '' || isPositivePrice(value), PRICE_MESSAGE),
  initialTp: z
    .string()
    .trim()
    .refine((value) => value === '' || isPositivePrice(value), PRICE_MESSAGE),
});

export type OpenFormValues = z.input<typeof openSchema>;

/** The plan's values as the start of the opening (entry, size, SL and TP as planned). */
export function toOpenFormValues(trade: Trade): OpenFormValues {
  return {
    openedAt: '',
    entryPrice: trade.planned.entry ?? '',
    size: trade.planned.size ?? '',
    initialSl: trade.planned.sl ?? '',
    initialTp: trade.planned.tp ?? '',
  };
}

export function toOpenRequest(values: OpenFormValues, timeZone: string, version: number): OpenTradeRequest {
  return {
    openedAt: fromWallInput(values.openedAt, timeZone),
    entryPrice: values.entryPrice,
    size: values.size,
    initialSl: orNull(values.initialSl),
    initialTp: orNull(values.initialTp),
    version,
  };
}

/** The exits editor of a Trade of `size`: no more than the size in all. */
export function exitsFormSchema(size: string) {
  return z.object({ exits: exitsSchema }).superRefine((values, ctx) => {
    const total = exitsTotal(values.exits);
    if (total > sizeUnits(size)) {
      ctx.addIssue({
        code: 'custom',
        path: ['exits', 'root'],
        message: `The exits add up to ${formatUnits(total)}, more than the trade's size of ${size}.`,
      });
    }
  });
}

/** The start of the day `date` (`YYYY-MM-DD`) in `timeZone`, as an ISO instant: the filter's inclusive `from`. */
export function startOfDay(date: string, timeZone: string): string {
  return fromWallInput(`${date}T00:00`, timeZone);
}

/** The start of the day after `date` in `timeZone`: the filter's exclusive `to`, so `date` itself is included. */
export function endOfDay(date: string, timeZone: string): string {
  const [year = 0, month = 1, day = 1] = date.split('-').map(Number);
  const next = new Date(year, month - 1, day + 1);
  return fromWallInput(`${next.getFullYear()}-${pad(next.getMonth() + 1)}-${pad(next.getDate())}T00:00`, timeZone);
}
