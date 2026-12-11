import { isSiteLink } from './link';

describe('isSiteLink', () => {
  it.each(['/forum/t/7', '/forum/t/7#r12', '/account/notifications?x=1'])(
    'accepts %s when it is a site path',
    (link) => {
      expect(isSiteLink(link)).toBe(true);
    },
  );

  it.each(['https://evil.example', '//evil.example', '/\\evil.example', 'javascript:alert(1)', ''])(
    'refuses %s when it could leave the site',
    (link) => {
      expect(isSiteLink(link)).toBe(false);
    },
  );
});
