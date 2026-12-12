import { hideSchema, moveSchema } from './schemas';

describe('hideSchema', () => {
  it('trims the reason and accepts an empty one when it is left out', () => {
    expect(hideSchema.parse({ reason: '  spam link  ' }).reason).toBe('spam link');
    expect(hideSchema.parse({ reason: '   ' }).reason).toBe('');
  });

  it('refuses a reason outside 3 to 300 characters when one is given', () => {
    expect(hideSchema.safeParse({ reason: ' ab ' }).success).toBe(false);
    expect(hideSchema.safeParse({ reason: 'a'.repeat(301) }).success).toBe(false);
    expect(hideSchema.safeParse({ reason: 'a'.repeat(300) }).success).toBe(true);
  });
});

describe('moveSchema', () => {
  it('refuses a move without a category when none is chosen', () => {
    expect(moveSchema.safeParse({ categoryId: '' }).success).toBe(false);
    expect(moveSchema.safeParse({ categoryId: 'c2' }).success).toBe(true);
  });
});
