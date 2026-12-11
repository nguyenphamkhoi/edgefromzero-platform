import type { AuthUser } from '../../shared/auth/authStore';
import type { ForumCategory, ThreadListItem, ThreadView } from './types';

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

export const author = { id: 'u1', handle: 'ada', displayName: 'Ada', avatarUrl: null, trustLevel: 1 };

export function thread(overrides: Partial<ThreadView> = {}): ThreadView {
  return {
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
  };
}

export function member(perms: string[], id = 'u1'): AuthUser {
  return { id, handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms, mfa: false };
}
