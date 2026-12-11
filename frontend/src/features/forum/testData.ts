import type { AuthUser } from '../../shared/auth/authStore';
import type { ForumCategory, ForumTag, Reactions, ReplyPage, ReplyView, ThreadListItem, ThreadView } from './types';

// Fixtures shared by the forum tests.

export const strategy: ForumCategory = {
  id: 'c1',
  slug: 'strategy',
  name: 'Strategy',
  description: 'Systems and rules.',
  colour: '#2563eb',
  whoCanStart: 'EVERYONE',
  qaMode: false,
  system: false,
  threadCount: 2,
  latest: null,
};

export const news: ForumCategory = {
  ...strategy,
  id: 'c2',
  slug: 'news',
  name: 'News',
  description: null,
  whoCanStart: 'STAFF',
};

export function reactions(overrides: Partial<Reactions['counts']> = {}, mine: Reactions['mine'] = []): Reactions {
  return { counts: { thumbs_up: 0, heart: 0, target: 0, bulb: 0, laugh: 0, ...overrides }, mine };
}

export const author = { id: 'u1', handle: 'ada', displayName: 'Ada', avatarUrl: null, trustLevel: 1 };

export function thread(overrides: Partial<ThreadView> = {}): ThreadView {
  return {
    id: 't7',
    number: 7,
    slug: 'position-sizing-rules',
    title: 'Position sizing rules',
    bodyHtml: '<p>How much do you risk?</p>',
    category: { id: 'c1', slug: 'strategy', name: 'Strategy', colour: '#2563eb', qaMode: false },
    author,
    createdAt: '2026-12-11T10:00:00Z',
    editedAt: null,
    pinned: 'NONE',
    locked: false,
    replyCount: 0,
    viewCount: 3,
    solved: false,
    version: 2,
    hidden: false,
    reactions: reactions(),
    tags: [],
    pending: false,
    ...overrides,
  };
}

export function listItem(number: number, title: string): ThreadListItem {
  return {
    number,
    slug: title.toLowerCase().replace(/[^a-z0-9]+/g, '-'),
    title,
    category: { id: 'c1', slug: 'strategy', name: 'Strategy', colour: '#2563eb', qaMode: false },
    author,
    createdAt: '2026-12-11T10:00:00Z',
    lastReplyAt: '2026-12-11T10:00:00Z',
    replyCount: 1,
    viewCount: 5,
    pinned: 'NONE',
    locked: false,
    solved: false,
    tags: [],
  };
}

export function member(perms: string[], id = 'u1'): AuthUser {
  return { id, handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms, mfa: false };
}

export const otherAuthor = { id: 'u2', handle: 'bob_2', displayName: 'Bob', avatarUrl: null, trustLevel: 0 };

export function reply(number: number, overrides: Partial<ReplyView> = {}): ReplyView {
  return {
    id: `r${number}`,
    number,
    replyToNumber: null,
    author,
    bodyHtml: `<p>Reply ${number} text</p>`,
    createdAt: '2026-12-11T10:00:00Z',
    editedAt: null,
    deleted: false,
    version: 0,
    hidden: false,
    reactions: reactions(),
    pending: false,
    ...overrides,
  };
}

export function replyPage(items: ReplyView[], total = items.length, page = 0): ReplyPage {
  return { items, page, size: 20, total };
}

export function tag(slug: string, name: string, threadCount = 1): ForumTag {
  return { id: `t-${slug}`, slug, name, threadCount };
}
