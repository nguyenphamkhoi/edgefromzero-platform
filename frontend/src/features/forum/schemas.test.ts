import { canEditThread, threadPath } from './threadRules';
import { textOf, threadSchema } from './schemas';
import { member, thread } from './testData';

const CREATED = Date.parse('2026-12-11T10:00:00Z');
const DAY = 24 * 60 * 60 * 1000;

describe('threadSchema', () => {
  it('trims and collapses the title when it is valid', () => {
    const parsed = threadSchema.parse({ categoryId: 'c1', title: '  Risk  per\ntrade? ', bodyHtml: '<p>x</p>' });
    expect(parsed.title).toBe('Risk per trade?');
  });

  it('refuses a title outside 10 to 120 characters and a post without text', () => {
    expect(threadSchema.safeParse({ categoryId: 'c1', title: 'short', bodyHtml: '<p>x</p>' }).success).toBe(false);
    expect(threadSchema.safeParse({ categoryId: 'c1', title: 'a'.repeat(121), bodyHtml: '<p>x</p>' }).success).toBe(
      false,
    );
    expect(
      threadSchema.safeParse({ categoryId: 'c1', title: 'A long enough title', bodyHtml: '<p> </p>' }).success,
    ).toBe(false);
  });

  it('reads the text of editor HTML when entities stand for spaces', () => {
    expect(textOf('<p>&nbsp;</p>')).toBe('');
    expect(textOf('<p>Hi <b>there</b></p>')).toBe('Hi  there');
  });
});

describe('canEditThread', () => {
  it('lets the author edit until 24 hours after posting when they may write', () => {
    expect(canEditThread(member(['FORUM_PARTICIPATE']), thread(), CREATED + DAY)).toBe(true);
    expect(canEditThread(member(['FORUM_PARTICIPATE']), thread(), CREATED + DAY + 1)).toBe(false);
  });

  it('lets a moderator edit any thread when they hold FORUM_MODERATE', () => {
    const moderator = member(['FORUM_PARTICIPATE', 'FORUM_MODERATE'], 'mod');
    expect(canEditThread(moderator, thread({ author: null }), CREATED + 100 * DAY)).toBe(true);
  });

  it('refuses guests, other members and members who may not write', () => {
    expect(canEditThread(null, thread(), CREATED)).toBe(false);
    expect(canEditThread(member(['FORUM_PARTICIPATE'], 'other'), thread(), CREATED)).toBe(false);
    expect(canEditThread(member([]), thread(), CREATED)).toBe(false);
  });
});

describe('threadPath', () => {
  it('builds the address without a trailing slash when given a number and slug', () => {
    expect(threadPath(7, 'position-sizing')).toBe('/forum/t/7/position-sizing');
  });
});
