import { avatarProblem, profileSchema } from './schemas';

const valid = { displayName: 'Bob', handle: 'bob_1', bio: '', websiteUrl: '', timeZone: 'UTC' };

describe('profileSchema', () => {
  it('accepts the values when they are within the limits', () => {
    expect(profileSchema.safeParse(valid).success).toBe(true);
  });

  it('rejects a bio over 300 characters when it is too long', () => {
    expect(profileSchema.safeParse({ ...valid, bio: 'a'.repeat(301) }).success).toBe(false);
  });

  it('rejects a handle with capitals when it does not match the rule', () => {
    expect(profileSchema.safeParse({ ...valid, handle: 'Bob' }).success).toBe(false);
  });

  it('rejects a website that is not http or https when it is another scheme', () => {
    expect(profileSchema.safeParse({ ...valid, websiteUrl: 'javascript:alert(1)' }).success).toBe(false);
    expect(profileSchema.safeParse({ ...valid, websiteUrl: 'https://example.com/me' }).success).toBe(true);
  });
});

describe('avatarProblem', () => {
  it('names a problem when the type is not PNG or JPEG', () => {
    expect(avatarProblem({ type: 'image/gif', size: 10 })).toMatch(/PNG or JPEG/);
  });

  it('names a problem when the file is over 10 MB', () => {
    expect(avatarProblem({ type: 'image/png', size: 11 * 1024 * 1024 })).toMatch(/10 MB/);
  });

  it('gives no problem when the file is a small PNG', () => {
    expect(avatarProblem({ type: 'image/png', size: 1000 })).toBeUndefined();
  });
});
