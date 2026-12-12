import { categorySchema, EMPTY_CATEGORY, toRequest } from './schemas';

const valid = { ...EMPTY_CATEGORY, name: ' Strategy ', slug: 'strategy', colour: '#AABBCC', position: 5 };

describe('categorySchema', () => {
  it('accepts a valid category and trims its text when the fields keep the limits', () => {
    const parsed = categorySchema.parse(valid);

    expect(parsed.name).toBe('Strategy');
    expect(toRequest(parsed)).toEqual({
      name: 'Strategy',
      slug: 'strategy',
      description: null,
      position: 5,
      colour: '#aabbcc',
      whoCanStart: 'EVERYONE',
      qaMode: false,
    });
  });

  it.each([
    ['name', { name: 'S' }],
    ['name', { name: 'x'.repeat(51) }],
    ['slug', { slug: 'Bad Slug' }],
    ['slug', { slug: 'a--b' }],
    ['slug', { slug: 'x'.repeat(41) }],
    ['description', { description: 'd'.repeat(301) }],
    ['position', { position: 10000 }],
    ['position', { position: -1 }],
    ['position', { position: 1.5 }],
    ['position', { position: null }],
    ['colour', { colour: 'red' }],
  ])('refuses the %s when it breaks a rule', (field, change) => {
    const result = categorySchema.safeParse({ ...valid, ...change });

    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.path).toEqual([field]);
  });
});
