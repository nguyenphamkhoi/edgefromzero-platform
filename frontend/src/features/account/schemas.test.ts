import { changeEmailSchema, changePasswordSchema } from './schemas';

describe('changePasswordSchema', () => {
  const valid = {
    currentPassword: 'old-password',
    newPassword: 'a-long-new-passphrase',
    confirm: 'a-long-new-passphrase',
  };

  it('accepts a complete form', () => {
    expect(changePasswordSchema.safeParse(valid).success).toBe(true);
  });

  it('rejects a short new password', () => {
    expect(changePasswordSchema.safeParse({ ...valid, newPassword: 'short', confirm: 'short' }).success).toBe(false);
  });

  it('rejects a confirmation that differs', () => {
    const result = changePasswordSchema.safeParse({ ...valid, confirm: 'other-long-passphrase' });
    expect(result.success).toBe(false);
  });

  it('rejects an empty current password', () => {
    expect(changePasswordSchema.safeParse({ ...valid, currentPassword: '' }).success).toBe(false);
  });
});

describe('changeEmailSchema', () => {
  it('lower-cases and trims the new address', () => {
    const result = changeEmailSchema.parse({ newEmail: '  New@Example.com ', currentPassword: 'x' });
    expect(result.newEmail).toBe('new@example.com');
  });

  it('rejects an invalid address', () => {
    expect(changeEmailSchema.safeParse({ newEmail: 'nope', currentPassword: 'x' }).success).toBe(false);
  });
});
