import { member } from './testData';
import { linkHint, linksIn, mayUploadImages, showsLinkHint } from './antiSpam';

describe('antiSpam', () => {
  it('counts the links with an address when the HTML holds anchors', () => {
    expect(linksIn('<p><a href="https://a.example">a</a> and <a href="/forum">b</a> <a>c</a></p>')).toBe(2);
    expect(linksIn('<p>no links</p>')).toBe(0);
  });

  it('leaves out the profile links of mentions when the HTML holds them', () => {
    expect(
      linksIn('<p><a data-mention="" href="/members/ada">@ada</a> see <a href="https://a.example">a</a></p>'),
    ).toBe(1);
  });

  it('offers images from trust level 1 when the member does not moderate', () => {
    const user = member(['FORUM_PARTICIPATE']);
    expect(mayUploadImages(user, 0)).toBe(false);
    expect(mayUploadImages(user, undefined)).toBe(false);
    expect(mayUploadImages(user, 1)).toBe(true);
    expect(mayUploadImages(null, 3)).toBe(false);
  });

  it('offers images and no link hint when the member holds FORUM_MODERATE', () => {
    const moderator = member(['FORUM_PARTICIPATE', 'FORUM_MODERATE']);
    expect(mayUploadImages(moderator, 0)).toBe(true);
    expect(showsLinkHint(moderator, 0)).toBe(false);
  });

  it('shows the remaining links when the member is at trust level 0', () => {
    const user = member(['FORUM_PARTICIPATE']);
    expect(showsLinkHint(user, 0)).toBe(true);
    expect(showsLinkHint(user, 1)).toBe(false);
    expect(linkHint('<p><a href="https://a.example">a</a></p>')).toMatch(/^You can add 1 more link to this post\./);
    expect(linkHint('<p><a href="/a">a</a><a href="/b">b</a><a href="/c">c</a></p>')).toMatch(/add 0 more links/);
  });
});
