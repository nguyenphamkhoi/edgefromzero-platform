import {
  emptyTrade,
  endOfDay,
  exitsFormSchema,
  formatUnits,
  fromWallInput,
  parseTags,
  sizeUnits,
  startOfDay,
  toCreateRequest,
  toExitFormValues,
  toFormValues,
  toWallInput,
  tradeSchema,
  type TradeFormValues,
} from './schemas';
import type { Trade } from './types';

const open: TradeFormValues = {
  ...emptyTrade('OPEN'),
  accountId: 'a1',
  instrumentId: 'i1',
  openedAt: '2026-03-02T10:00',
  entryPrice: '2034.55',
  size: '1',
};

const issues = (values: TradeFormValues) => {
  const result = tradeSchema.safeParse(values);
  return result.success ? [] : result.error.issues.map((issue) => `${issue.path.join('.')}: ${issue.message}`);
};

const exit = (size: string) => ({ exitedAt: '2026-03-02T11:00', price: '2040', size, result: '' });

const trade: Trade = {
  id: 't1',
  accountId: 'a1',
  accountName: 'FTMO',
  currency: 'USD',
  instrumentId: 'i1',
  symbol: 'XAUUSD',
  setupId: null,
  setupName: null,
  direction: 'LONG',
  status: 'CLOSED',
  timeframe: 'H1',
  planned: { entry: '2034', sl: '2030', tp: null, size: '1' },
  openedAt: '2026-03-02T09:00:00Z',
  closedAt: '2026-03-02T10:00:00Z',
  entryPrice: '2034.55',
  size: '1',
  initialSl: '2030',
  initialTp: null,
  finalSl: null,
  finalTp: null,
  commission: '-7',
  swap: '0',
  grossResult: '545',
  netResult: '538',
  initialRisk: '455',
  rMultiple: '1.1978',
  durationSeconds: 3600,
  planVsExecution: {
    entry: { planned: '2034', actual: '2034.55' },
    sl: { planned: '2030', actual: '2030' },
    tp: { planned: null, actual: null },
    size: { planned: '1', actual: '1' },
  },
  exits: [
    { exitedAt: '2026-03-02T09:30:00Z', price: '2037', size: '0.5', result: '100', resultEntered: true },
    { exitedAt: '2026-03-02T10:00:00Z', price: '2040', size: '0.5', result: '272.5', resultEntered: false },
  ],
  tags: ['breakout', 'london'],
  ruleFlags: [],
  source: 'MANUAL',
  createdAt: '2026-03-02T09:00:00Z',
  updatedAt: '2026-03-02T10:00:00Z',
  version: 3,
};

describe('trade schemas', () => {
  it('adds sizes exactly when they have four decimals', () => {
    expect(sizeUnits('0.1') + sizeUnits('0.2')).toBe(sizeUnits('0.3'));
    expect(formatUnits(sizeUnits('1.25'))).toBe('1.25');
    expect(formatUnits(sizeUnits('2'))).toBe('2');
  });

  it('accepts an open trade when its exits stay within the size', () => {
    expect(issues({ ...open, exits: [exit('0.4'), exit('0.6')] })).toEqual([]);
  });

  it('refuses exits when they add up to more than the size', () => {
    expect(issues({ ...open, exits: [exit('0.6'), exit('0.6')] })).toEqual([
      "exits.root: The exits add up to 1.2, more than the trade's size of 1.",
    ]);
  });

  it('refuses a closed trade when its exits do not add up to the size', () => {
    expect(issues({ ...open, stage: 'CLOSED', exits: [exit('0.5')] })).toEqual([
      'exits.root: A closed trade needs exits that add up to its size of 1.',
    ]);
  });

  it('asks for the plan when the stage is planned', () => {
    expect(
      issues({ ...emptyTrade('PLANNED'), accountId: 'a1', instrumentId: 'i1' }).map((i) => i.split(':')[0]),
    ).toEqual(['plannedEntry', 'plannedSl', 'plannedSize']);
  });

  it('asks for the opening when the stage is open', () => {
    expect(issues({ ...open, openedAt: '', entryPrice: '0', size: '' }).map((i) => i.split(':')[0])).toEqual([
      'openedAt',
      'entryPrice',
      'size',
    ]);
  });

  it('refuses a tag when it has other characters', () => {
    expect(issues({ ...open, tags: 'breakout, new york!' })).toHaveLength(1);
    expect(parseTags(' Breakout, london  breakout ')).toEqual(['breakout', 'london']);
  });

  it('reads times in the profile zone when it builds the request', () => {
    const request = toCreateRequest({ ...open, plannedEntry: '2034', exits: [exit('1')] }, 'Europe/Berlin');

    expect(request.openedAt).toBe('2026-03-02T09:00:00.000Z');
    expect(request.exits[0]?.exitedAt).toBe('2026-03-02T10:00:00.000Z');
    expect(request.exits[0]?.result).toBeNull();
    expect(request.planned).toEqual({ entry: '2034', sl: null, tp: null, size: null });
    expect(request.status).toBe('OPEN');
  });

  it('sends no execution when the stage is planned', () => {
    const request = toCreateRequest(
      { ...open, stage: 'PLANNED', plannedEntry: '1', plannedSl: '0.9', plannedSize: '1' },
      'UTC',
    );

    expect(request.openedAt).toBeNull();
    expect(request.entryPrice).toBeNull();
    expect(request.exits).toEqual([]);
  });

  it('shows a loaded trade in the profile zone when it is edited', () => {
    const values = toFormValues(trade, 'Europe/Berlin');

    expect(values.stage).toBe('OPEN');
    expect(values.openedAt).toBe('2026-03-02T10:00');
    expect(values.tags).toBe('breakout, london');
    expect(toExitFormValues(trade, 'UTC').map((e) => e.result)).toEqual(['100', '']);
    expect(toWallInput('2026-07-01T12:00:00Z', 'America/New_York')).toBe('2026-07-01T08:00');
    expect(fromWallInput('2026-07-01T08:00', 'America/New_York')).toBe('2026-07-01T12:00:00.000Z');
  });

  it('covers whole days in the profile zone when the list filters by date', () => {
    expect(startOfDay('2026-03-02', 'Europe/Berlin')).toBe('2026-03-01T23:00:00.000Z');
    expect(endOfDay('2026-03-31', 'UTC')).toBe('2026-04-01T00:00:00.000Z');
  });

  it('refuses edited exits when they exceed the size', () => {
    expect(exitsFormSchema('1').safeParse({ exits: [exit('1'), exit('0.0001')] }).success).toBe(false);
    expect(exitsFormSchema('1').safeParse({ exits: [exit('1')] }).success).toBe(true);
  });
});
