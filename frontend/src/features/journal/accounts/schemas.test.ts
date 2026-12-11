import { accountSchema, EMPTY_ACCOUNT, offsetValues, toRequest, toUpdateRequest } from './schemas';
import type { TradingAccount } from './types';

const valid = { ...EMPTY_ACCOUNT, name: ' FTMO 100k ', currency: 'eur', startingBalance: '100000.50' };

const account: TradingAccount = {
  id: 'a1',
  name: 'FTMO 100k',
  broker: null,
  platform: 'MT5',
  kind: 'DEMO',
  currency: 'EUR',
  serverUtcOffsetMinutes: 120,
  startingBalance: '100000',
  archived: false,
  loginLinked: false,
  version: 4,
};

describe('accountSchema', () => {
  it('trims the name and upper-cases the currency when the values are valid', () => {
    const result = accountSchema.parse(valid);
    expect(result.name).toBe('FTMO 100k');
    expect(result.currency).toBe('EUR');
  });

  it('refuses a balance with five decimals or a minus sign when the amount is out of the column', () => {
    expect(accountSchema.safeParse({ ...valid, startingBalance: '1.12345' }).success).toBe(false);
    expect(accountSchema.safeParse({ ...valid, startingBalance: '-1' }).success).toBe(false);
  });

  it('refuses an offset off the 15-minute steps when the member types one', () => {
    expect(accountSchema.safeParse({ ...valid, serverUtcOffsetMinutes: 130 }).success).toBe(false);
    expect(accountSchema.safeParse({ ...valid, serverUtcOffsetMinutes: 900 }).success).toBe(false);
  });

  it('refuses a blank name when the member leaves it empty', () => {
    expect(accountSchema.safeParse({ ...valid, name: '   ' }).success).toBe(false);
  });
});

describe('offsetValues', () => {
  it('lists every quarter hour from UTC-12:00 to UTC+14:00 when called', () => {
    const values = offsetValues();
    expect(values[0]).toBe(-720);
    expect(values.at(-1)).toBe(840);
    expect(values).toHaveLength(105);
  });
});

describe('toRequest', () => {
  it('sends a blank broker as null when the member leaves it empty', () => {
    expect(toRequest(accountSchema.parse(valid)).broker).toBeNull();
  });
});

describe('toUpdateRequest', () => {
  it('keeps the fields and the version and sets archived when the member archives the account', () => {
    expect(toUpdateRequest(account, true)).toEqual({
      name: 'FTMO 100k',
      broker: null,
      platform: 'MT5',
      kind: 'DEMO',
      currency: 'EUR',
      serverUtcOffsetMinutes: 120,
      startingBalance: '100000',
      archived: true,
      version: 4,
    });
  });
});
