import { EMPTY_INSTRUMENT, instrumentSchema, toRequest } from './schemas';

const valid = {
  ...EMPTY_INSTRUMENT,
  symbol: 'GER40.cash',
  contractSize: '1',
  tickSize: '0.01',
  tickValue: '0.0112',
  quoteCurrency: 'eur',
};

describe('instrumentSchema', () => {
  it('accepts a broker symbol with a dot and upper-cases the quote currency when the values are valid', () => {
    expect(toRequest(instrumentSchema.parse(valid))).toEqual({
      symbol: 'GER40.cash',
      contractSize: '1',
      tickSize: '0.01',
      tickValue: '0.0112',
      digits: 2,
      quoteCurrency: 'EUR',
    });
  });

  it('refuses zero sizes and a tick value with five decimals when the numbers are out of range', () => {
    expect(instrumentSchema.safeParse({ ...valid, contractSize: '0' }).success).toBe(false);
    expect(instrumentSchema.safeParse({ ...valid, tickSize: '0.00000000' }).success).toBe(false);
    expect(instrumentSchema.safeParse({ ...valid, tickValue: '0.00001' }).success).toBe(false);
  });

  it('refuses a symbol with a space and digits above 8 when the member types them', () => {
    expect(instrumentSchema.safeParse({ ...valid, symbol: 'XAU USD' }).success).toBe(false);
    expect(instrumentSchema.safeParse({ ...valid, digits: 9 }).success).toBe(false);
  });
});
