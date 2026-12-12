import { describe, expect, it } from 'vitest';
import { changeSlugSchema, createRedirectSchema, normalizePath, updateRedirectSchema } from './schemas';

describe('redirect schemas', () => {
  it('adds the trailing slash when a path has none', () => {
    expect(normalizePath(' /posts/old ')).toBe('/posts/old/');
    expect(createRedirectSchema.parse({ fromPath: '/posts/old', toPath: '/posts/new/' })).toEqual({
      fromPath: '/posts/old/',
      toPath: '/posts/new/',
    });
  });

  it('refuses an absolute URL or another path when a post path is needed', () => {
    for (const toPath of ['https://evil.example/posts/x/', '/forum/x/', '/posts/Bad/', '', '/posts//']) {
      expect(updateRedirectSchema.safeParse({ toPath }).success).toBe(false);
    }
  });

  it('refuses the same address on both sides when creating', () => {
    const result = createRedirectSchema.safeParse({ fromPath: '/posts/a/', toPath: '/posts/a' });
    expect(result.success).toBe(false);
  });

  it('refuses a path longer than 100 characters when creating', () => {
    const long = `/posts/${'a'.repeat(93)}/`;
    expect(createRedirectSchema.safeParse({ fromPath: long, toPath: '/posts/b/' }).success).toBe(false);
  });

  it('accepts a slug of lowercase words when changing an address', () => {
    expect(changeSlugSchema.parse({ newSlug: ' risk-of-ruin-2 ' })).toEqual({ newSlug: 'risk-of-ruin-2' });
    for (const newSlug of ['', 'Risk', 'a--b', '-a', 'a'.repeat(81)]) {
      expect(changeSlugSchema.safeParse({ newSlug }).success).toBe(false);
    }
  });
});
