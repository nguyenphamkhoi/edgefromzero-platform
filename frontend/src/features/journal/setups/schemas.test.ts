import { EMPTY_SETUP, moveItem, setupSchema, toRequest } from './schemas';

describe('setupSchema', () => {
  it('accepts a setup and trims its texts when every field is within the limits', () => {
    const result = setupSchema.safeParse({
      ...EMPTY_SETUP,
      name: '  Breakout ',
      timeframes: ['H4', 'M15'],
      rules: [' Trend on H4 ', 'Retest holds'],
    });

    expect(result.success).toBe(true);
    expect(result.data?.name).toBe('Breakout');
    expect(result.data?.rules).toEqual(['Trend on H4', 'Retest holds']);
  });

  it('refuses the setup when no timeframe is chosen or a rule is blank', () => {
    const result = setupSchema.safeParse({ ...EMPTY_SETUP, name: 'Breakout', rules: ['ok', '   '] });

    expect(result.success).toBe(false);
    const paths = result.error?.issues.map((issue) => issue.path.join('.'));
    expect(paths).toEqual(expect.arrayContaining(['timeframes', 'rules.1']));
  });

  it('refuses more than 20 confluences when the list is too long', () => {
    const result = setupSchema.safeParse({
      ...EMPTY_SETUP,
      name: 'Breakout',
      timeframes: ['H1'],
      confluences: Array.from({ length: 21 }, (_, i) => `Item ${i}`),
    });

    expect(result.error?.issues[0]?.message).toBe('Keep at most 20 confluences.');
  });
});

describe('toRequest', () => {
  it('sends the timeframes shortest first, a blank description as null and the rules in order when converting', () => {
    const data = setupSchema.parse({
      name: 'Breakout',
      description: ' ',
      timeframes: ['D1', 'M5'],
      rules: ['b', 'a'],
      confluences: [],
    });

    expect(toRequest(data)).toEqual({
      name: 'Breakout',
      description: null,
      timeframes: ['M5', 'D1'],
      rules: ['b', 'a'],
      confluences: [],
    });
  });
});

describe('moveItem', () => {
  it('moves one item and keeps the others in order when both positions exist', () => {
    expect(moveItem(['a', 'b', 'c'], 2, 0)).toEqual(['c', 'a', 'b']);
  });

  it('returns the list unchanged when a position is out of range', () => {
    expect(moveItem(['a', 'b'], 0, -1)).toEqual(['a', 'b']);
  });
});
