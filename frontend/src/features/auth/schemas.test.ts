import { registerSchema } from './schemas';

const valid = { email: 'Bob@Example.com ', password: 'a-long-password', displayName: ' Bob ', handle: 'bob_1' };

describe('registerSchema', () => {
  it('trims and lower-cases the email and trims the display name when the input is valid', () => {
    const result = registerSchema.parse(valid);

    expect(result.email).toBe('bob@example.com');
    expect(result.displayName).toBe('Bob');
  });

  it.each([
    ['email', { email: 'not-an-email' }],
    ['email', { email: `${'a'.repeat(250)}@x.io` }],
    ['password', { password: 'short' }],
    ['password', { password: 'x'.repeat(129) }],
    ['displayName', { displayName: '   ' }],
    ['displayName', { displayName: 'x'.repeat(51) }],
    ['handle', { handle: 'ab' }],
    ['handle', { handle: 'Bob' }],
    ['handle', { handle: 'a'.repeat(21) }],
    ['handle', { handle: 'bad-handle' }],
  ])('rejects %s when %j is given', (field, patch) => {
    const result = registerSchema.safeParse({ ...valid, ...patch });

    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.path[0]).toBe(field);
  });
});
