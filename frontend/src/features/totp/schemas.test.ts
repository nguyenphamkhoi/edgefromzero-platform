import { confirmSchema, disableSchema, groupSecret } from './schemas';

describe('confirmSchema', () => {
  it('accepts a 6-digit code when it has spaces around it', () => {
    expect(confirmSchema.safeParse({ code: ' 123456 ' }).data).toEqual({ code: '123456' });
  });

  it.each(['12345', '1234567', 'abcdef', ''])('refuses %j when it is not 6 digits', (code) => {
    expect(confirmSchema.safeParse({ code }).success).toBe(false);
  });
});

describe('disableSchema', () => {
  it('accepts a code and a recovery code in any case', () => {
    expect(disableSchema.safeParse({ code: '123456' }).success).toBe(true);
    expect(disableSchema.safeParse({ code: 'abcde-fg234' }).data).toEqual({ code: 'ABCDE-FG234' });
  });

  it('refuses text that is neither when it has the wrong shape', () => {
    expect(disableSchema.safeParse({ code: 'abcdefg234' }).success).toBe(false);
  });
});

describe('groupSecret', () => {
  it('groups the secret by four when it is shown', () => {
    expect(groupSecret('ABCDEFGHIJ')).toBe('ABCD EFGH IJ');
  });
});
