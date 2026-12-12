import type { SettingView } from './types';

/** The settings answer with every key at its default (ADR 0012, plan decision 44), for tests. */
const DEFAULTS: [string, SettingView['group'], unknown][] = [
  ['site.name', 'SITE', 'EdgeFromZero'],
  ['site.tagline', 'SITE', ''],
  ['site.description', 'SITE', ''],
  ['site.socialLinks', 'SITE', []],
  ['site.banner', 'SITE', ''],
  ['site.betaBadge', 'SITE', true],
  ['registration.open', 'REGISTRATION', true],
  ['trust.level1.readMinutes', 'TRUST_LEVELS', 30],
  ['trust.level1.replies', 'TRUST_LEVELS', 5],
  ['trust.level1.accountDays', 'TRUST_LEVELS', 2],
  ['trust.level2.replies', 'TRUST_LEVELS', 20],
  ['trust.level2.accountDays', 'TRUST_LEVELS', 10],
  ['trust.level2.maxUpheldReports', 'TRUST_LEVELS', 0],
  ['forum.limits.level0.threadsPerDay', 'FORUM_LIMITS', 3],
  ['forum.limits.level0.repliesPerDay', 'FORUM_LIMITS', 20],
  ['forum.limits.level0.linksPerPost', 'FORUM_LIMITS', 2],
  ['forum.limits.level1.threadsPerDay', 'FORUM_LIMITS', 10],
  ['forum.limits.level1.repliesPerDay', 'FORUM_LIMITS', 50],
  ['forum.limits.level1.linksPerPost', 'FORUM_LIMITS', 5],
  ['forum.limits.level2.threadsPerDay', 'FORUM_LIMITS', 20],
  ['forum.limits.level2.repliesPerDay', 'FORUM_LIMITS', 100],
  ['forum.limits.level2.linksPerPost', 'FORUM_LIMITS', ''],
  ['forum.limits.level3.threadsPerDay', 'FORUM_LIMITS', ''],
  ['forum.limits.level3.repliesPerDay', 'FORUM_LIMITS', ''],
  ['forum.limits.level3.linksPerPost', 'FORUM_LIMITS', ''],
  ['forum.limits.imageMinLevel', 'FORUM_LIMITS', 1],
  ['forum.limits.youtubeMinLevel', 'FORUM_LIMITS', 2],
  ['quota.contentImageMb', 'QUOTAS', 200],
  ['quota.forumImageMb', 'QUOTAS', 50],
  ['quota.journalImageMb', 'QUOTAS', 500],
];

/** Every key at its default; `overrides` give a stored value (with an `updatedAt`). */
export function testSettings(overrides: Record<string, unknown> = {}): SettingView[] {
  return DEFAULTS.map(([key, group, defaultValue]) =>
    Object.hasOwn(overrides, key)
      ? { key, group, value: overrides[key], defaultValue, updatedAt: '2026-12-11T08:00:00Z' }
      : { key, group, value: defaultValue, defaultValue, updatedAt: null },
  );
}
