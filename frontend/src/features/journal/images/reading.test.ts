import { formValueOf, readingFills, readingSummary } from './reading';
import type { ChartReadValue, ChartReadingFields } from './types';

const read = (value: string): ChartReadValue => ({ value, confidence: 0.9, sourceText: value });
const context = { timeZone: 'Asia/Ho_Chi_Minh', instruments: [{ id: 'i-gold', symbol: 'XAUUSD' }] };

const fields: ChartReadingFields = {
  symbol: read('xauusd'),
  timeframe: read('H1'),
  direction: read('SHORT'),
  entry: read('2041.35'),
  stopLoss: read('2048.00'),
  takeProfit: read('2030.00'),
  time: read('2026-12-01T08:15:00Z'),
};

describe('formValueOf', () => {
  it('turns each read value into its form value when the form has one', () => {
    expect(formValueOf('symbol', read('xauusd'), context)).toBe('i-gold');
    expect(formValueOf('symbol', read('BTCUSD'), context)).toBeNull();
    expect(formValueOf('timeframe', read('H4'), context)).toBe('H4');
    expect(formValueOf('timeframe', read('H2'), context)).toBeNull();
    expect(formValueOf('direction', read('LONG'), context)).toBe('LONG');
    expect(formValueOf('direction', read('UP'), context)).toBeNull();
    expect(formValueOf('entry', read('1.08450'), context)).toBe('1.08450');
    expect(formValueOf('entry', read('-1'), context)).toBeNull();
    expect(formValueOf('time', read('2026-12-01T08:15:00Z'), context)).toBe('2026-12-01T15:15');
    expect(formValueOf('time', read('yesterday'), context)).toBeNull();
  });
});

describe('readingFills', () => {
  it('never fills a field that had a value when the form already holds some', () => {
    const values: Record<string, string> = { instrument: '', entry: '2040.00', sl: '', tp: '2029', time: '' };

    const fills = readingFills(
      fields,
      { symbol: 'instrument', entry: 'entry', stopLoss: 'sl', takeProfit: 'tp', time: 'time' },
      (name) => values[name] === '',
      context,
    );

    expect(fills.map((fill) => [fill.field, fill.value])).toEqual([
      ['instrument', 'i-gold'],
      ['sl', '2048.00'],
      ['time', '2026-12-01T15:15'],
    ]);
    expect(fills.every((fill) => values[fill.field] === '')).toBe(true);
    expect(fills[1]?.read).toEqual(fields.stopLoss);
  });

  it('fills nothing when a value was not read or the form has no field for it', () => {
    expect(readingFills({}, { entry: 'entry' }, () => true, context)).toEqual([]);
    expect(readingFills(fields, { direction: 'direction' }, () => false, context)).toEqual([]);
    expect(readingFills({ symbol: read('BTCUSD') }, { symbol: 'instrument' }, () => true, context)).toEqual([]);
  });
});

describe('readingSummary', () => {
  it('counts the fields filled when a reading is applied', () => {
    expect(readingSummary(0)).toBe('Nothing was read for an empty field.');
    expect(readingSummary(1)).toBe('1 empty field filled from the image: confirm each before saving.');
    expect(readingSummary(3)).toContain('3 empty fields');
  });
});
