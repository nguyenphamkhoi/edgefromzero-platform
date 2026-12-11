import { slugOf, tagSchema } from './schemas';

describe('tagSchema', () => {
  it('trims the name and makes runs of white space one space when the name is valid', () => {
    expect(tagSchema.parse({ name: '  Risk   management ' }).name).toBe('Risk management');
  });

  it.each([['R'], ['x'.repeat(31)], ['  '], ['---']])('refuses %j when the name breaks the rules', (name) => {
    expect(tagSchema.safeParse({ name }).success).toBe(false);
  });
});

describe('slugOf', () => {
  it('lower-cases the name and joins the words with dashes when the name has other characters', () => {
    expect(slugOf('  Risk & Money!  ')).toBe('risk-money');
    expect(slugOf('XAU/USD')).toBe('xau-usd');
  });

  it('cuts the slug to 30 characters without a trailing dash when the name is long', () => {
    expect(slugOf(`${'a'.repeat(29)} b`)).toBe('a'.repeat(29));
  });
});
