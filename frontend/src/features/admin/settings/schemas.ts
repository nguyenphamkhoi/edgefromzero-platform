import type { FieldPath } from 'react-hook-form';
import { z } from 'zod';
import type { SettingGroup, SettingView } from './types';

/*
 * ADM-05: the settings form mirrors the API's limits (spec §7 Result). The form values are nested so that a setting
 * key is also its form path (`trust.level2.replies`), and a `SETTING_INVALID` answer lands on the field it names.
 */

const MAX_SOCIAL_LINKS = 8;
const LINK_NAME_MAX = 30;
const LINK_URL_MAX = 200;
/** The trust levels the forum limits are given for (ADR 0012). */
const LEVELS = [0, 1, 2, 3] as const;

const number = (value: number) => value.toLocaleString('en-US');

/** No line breaks or control characters (C0, DEL, C1), as the server checks. */
function isOneLine(value: string): boolean {
  for (const char of value) {
    const code = char.codePointAt(0) ?? 0;
    if (code < 0x20 || (code >= 0x7f && code <= 0x9f)) return false;
  }
  return true;
}

/** An absolute `https` address with a host and no user info, without spaces. */
export function isHttpsAddress(value: string): boolean {
  if (!isOneLine(value) || /\s/.test(value)) return false;
  try {
    const url = new URL(value);
    return url.protocol === 'https:' && url.hostname !== '' && url.username === '' && url.password === '';
  } catch {
    return false;
  }
}

const ONE_LINE = 'Use one line without control characters.';

function text(min: number, max: number) {
  return z
    .string()
    .trim()
    .min(min, min === 1 ? 'Enter a value.' : `Use at least ${min} characters.`)
    .max(max, `Use at most ${max} characters.`)
    .refine(isOneLine, ONE_LINE);
}

/** A whole number from `min` to `max`; the empty input (`null`) is refused. */
function count(min: number, max: number) {
  const message = `Enter a whole number from ${number(min)} to ${number(max)}.`;
  return z
    .number({ error: message })
    .int(message)
    .min(min, message)
    .max(max, message)
    .nullable()
    .refine((value) => value !== null, message);
}

/** A whole number from 0 to `max`, or empty (`null`) for no limit. */
function limit(max: number) {
  const message = `Enter a whole number from 0 to ${number(max)}, or leave it empty for no limit.`;
  return z.number({ error: message }).int(message).min(0, message).max(max, message).nullable();
}

const socialLink = z.object({
  name: z
    .string()
    .trim()
    .min(1, 'Enter a name.')
    .max(LINK_NAME_MAX, `Use at most ${LINK_NAME_MAX} characters.`)
    .refine(isOneLine, ONE_LINE),
  url: z
    .string()
    .trim()
    .max(LINK_URL_MAX, `Use at most ${LINK_URL_MAX} characters.`)
    .refine(isHttpsAddress, 'Enter an https address, such as https://example.com/channel.'),
});

const levelLimits = z.object({ threadsPerDay: limit(1000), repliesPerDay: limit(10_000), linksPerPost: limit(100) });

type Issue = { path: (string | number)[]; message: string };

/** Level 2's thresholds not below level 1's; a level's forum limit not below the level under it (no limit is highest). */
function crossKeyIssues(values: SettingsFormData): Issue[] {
  const issues: Issue[] = [];
  const { level1, level2 } = values.trust;
  for (const name of ['replies', 'accountDays'] as const) {
    const lower = level1[name];
    const higher = level2[name];
    if (lower !== null && higher !== null && higher < lower) {
      issues.push({ path: ['trust', 'level2', name], message: `Must not be below level 1 (${number(lower)}).` });
    }
  }
  const limits = values.forum.limits;
  const pairs = [
    [1, limits.level0, limits.level1],
    [2, limits.level1, limits.level2],
    [3, limits.level2, limits.level3],
  ] as const;
  for (const [level, below, above] of pairs) {
    for (const name of ['threadsPerDay', 'repliesPerDay', 'linksPerPost'] as const) {
      const lower = below[name];
      const higher = above[name];
      if (higher === null) continue;
      if (lower === null) {
        issues.push({
          path: ['forum', 'limits', `level${level}`, name],
          message: `Level ${level - 1} has no limit, so leave this one empty too.`,
        });
      } else if (higher < lower) {
        issues.push({
          path: ['forum', 'limits', `level${level}`, name],
          message: `Must not be below level ${level - 1} (${number(lower)}).`,
        });
      }
    }
  }
  return issues;
}

export const settingsSchema = z
  .object({
    site: z.object({
      name: text(1, 60),
      tagline: text(0, 120),
      description: text(0, 300),
      socialLinks: z.array(socialLink).max(MAX_SOCIAL_LINKS, `Add at most ${MAX_SOCIAL_LINKS} links.`),
      banner: text(0, 200),
      betaBadge: z.boolean(),
    }),
    registration: z.object({ open: z.boolean() }),
    trust: z.object({
      level1: z.object({
        readMinutes: count(0, 100_000),
        replies: count(0, 100_000),
        accountDays: count(0, 3650),
      }),
      level2: z.object({
        replies: count(0, 100_000),
        accountDays: count(0, 3650),
        maxUpheldReports: count(0, 1000),
      }),
    }),
    forum: z.object({
      limits: z.object({
        level0: levelLimits,
        level1: levelLimits,
        level2: levelLimits,
        level3: levelLimits,
        imageMinLevel: count(0, 3),
        youtubeMinLevel: count(0, 3),
      }),
    }),
    quota: z.object({
      contentImageMb: count(1, 10_000),
      forumImageMb: count(1, 10_000),
      journalImageMb: count(1, 10_000),
    }),
  })
  .superRefine((values, ctx) => {
    for (const issue of crossKeyIssues(values)) ctx.addIssue({ code: 'custom', ...issue });
  });

export type SettingsFormValues = z.input<typeof settingsSchema>;
export type SettingsFormData = z.output<typeof settingsSchema>;
export type SettingPath = FieldPath<SettingsFormValues>;

/** How a setting's value is edited and sent. */
export type SettingKind = 'text' | 'flag' | 'count' | 'limit' | 'links';

export interface SettingMeta {
  key: SettingPath;
  group: SettingGroup;
  kind: SettingKind;
  label: string;
  help?: string;
  /** Characters, for the counter of a text field. */
  max?: number;
}

const forumLimits: SettingMeta[] = LEVELS.flatMap((level) => [
  {
    key: `forum.limits.level${level}.threadsPerDay`,
    group: 'FORUM_LIMITS',
    kind: 'limit',
    label: `Level ${level}: threads per day`,
  },
  {
    key: `forum.limits.level${level}.repliesPerDay`,
    group: 'FORUM_LIMITS',
    kind: 'limit',
    label: `Level ${level}: replies per day`,
  },
  {
    key: `forum.limits.level${level}.linksPerPost`,
    group: 'FORUM_LIMITS',
    kind: 'limit',
    label: `Level ${level}: links per post`,
  },
]);

/** Every setting the page edits, in the order of the API (`SiteSettingKeys.ALL`). */
export const SETTINGS: readonly SettingMeta[] = [
  { key: 'site.name', group: 'SITE', kind: 'text', label: 'Site name', max: 60 },
  { key: 'site.tagline', group: 'SITE', kind: 'text', label: 'Tagline', max: 120 },
  {
    key: 'site.description',
    group: 'SITE',
    kind: 'text',
    label: 'Description',
    max: 300,
    help: 'Used for search results and link previews.',
  },
  { key: 'site.socialLinks', group: 'SITE', kind: 'links', label: 'Social links' },
  {
    key: 'site.banner',
    group: 'SITE',
    kind: 'text',
    label: 'Announcement banner',
    max: 200,
    help: 'Shown above the header of every public page; leave it empty for none.',
  },
  {
    key: 'site.betaBadge',
    group: 'SITE',
    kind: 'flag',
    label: 'Show the Beta badge',
    help: 'Shown next to the site name while the site runs as a beta.',
  },
  {
    key: 'registration.open',
    group: 'REGISTRATION',
    kind: 'flag',
    label: 'Registration open',
    help: 'Off: nobody can create an account, by email or with Google or GitHub. Members still log in; invitations and password resets still work.',
  },
  { key: 'trust.level1.readMinutes', group: 'TRUST_LEVELS', kind: 'count', label: 'Level 1: minutes of reading' },
  { key: 'trust.level1.replies', group: 'TRUST_LEVELS', kind: 'count', label: 'Level 1: replies written' },
  { key: 'trust.level1.accountDays', group: 'TRUST_LEVELS', kind: 'count', label: 'Level 1: account age in days' },
  { key: 'trust.level2.replies', group: 'TRUST_LEVELS', kind: 'count', label: 'Level 2: replies written' },
  { key: 'trust.level2.accountDays', group: 'TRUST_LEVELS', kind: 'count', label: 'Level 2: account age in days' },
  {
    key: 'trust.level2.maxUpheldReports',
    group: 'TRUST_LEVELS',
    kind: 'count',
    label: 'Level 2: most upheld reports',
    help: 'A member with more upheld reports against them stays below level 2.',
  },
  ...forumLimits,
  {
    key: 'forum.limits.imageMinLevel',
    group: 'FORUM_LIMITS',
    kind: 'count',
    label: 'Lowest trust level for images',
  },
  {
    key: 'forum.limits.youtubeMinLevel',
    group: 'FORUM_LIMITS',
    kind: 'count',
    label: 'Lowest trust level for YouTube videos',
  },
  { key: 'quota.contentImageMb', group: 'QUOTAS', kind: 'count', label: 'Post images per member (MB)' },
  { key: 'quota.forumImageMb', group: 'QUOTAS', kind: 'count', label: 'Forum images per member (MB)' },
  { key: 'quota.journalImageMb', group: 'QUOTAS', kind: 'count', label: 'Journal images per member (MB)' },
];

export function settingMeta(key: string): SettingMeta | undefined {
  return SETTINGS.find((meta) => meta.key === key);
}

const emptyLimits = () => ({ threadsPerDay: null, repliesPerDay: null, linksPerPost: null });

/** The shape of the form with every value empty, filled from the API by `toFormValues`. */
function emptyFormValues(): SettingsFormValues {
  return {
    site: { name: '', tagline: '', description: '', socialLinks: [], banner: '', betaBadge: false },
    registration: { open: false },
    trust: {
      level1: { readMinutes: null, replies: null, accountDays: null },
      level2: { replies: null, accountDays: null, maxUpheldReports: null },
    },
    forum: {
      limits: {
        level0: emptyLimits(),
        level1: emptyLimits(),
        level2: emptyLimits(),
        level3: emptyLimits(),
        imageMinLevel: null,
        youtubeMinLevel: null,
      },
    },
    quota: { contentImageMb: null, forumImageMb: null, journalImageMb: null },
  };
}

/** The value at the dotted `path` of `values` (a setting key is a path). */
export function readPath(values: unknown, path: string): unknown {
  return path
    .split('.')
    .reduce<unknown>(
      (node, part) => (typeof node === 'object' && node !== null ? (node as Record<string, unknown>)[part] : undefined),
      values,
    );
}

function writePath(values: object, path: string, value: unknown): void {
  const parts = path.split('.');
  const last = parts.pop() ?? '';
  let node = values as Record<string, unknown>;
  for (const part of parts) node = node[part] as Record<string, unknown>;
  node[last] = value;
}

type FormLink = { name: string; url: string };

function toLinks(value: unknown): FormLink[] {
  if (!Array.isArray(value)) return [];
  return value
    .filter((item): item is Record<string, unknown> => typeof item === 'object' && item !== null)
    .map((item) => ({ name: String(item.name ?? ''), url: String(item.url ?? '') }));
}

/** An API value (`unknown` in the generated types) as the form edits it: a limit's `""` is the empty input. */
function toFormValue(kind: SettingKind, value: unknown): unknown {
  switch (kind) {
    case 'text':
      return typeof value === 'string' ? value : '';
    case 'flag':
      return value === true;
    case 'count':
    case 'limit':
      return typeof value === 'number' ? value : null;
    case 'links':
      return toLinks(value);
  }
}

/** A form value as the API takes it: an empty limit is `""` (no limit), because `null` resets a key. */
function toApiValue(kind: SettingKind, value: unknown): unknown {
  switch (kind) {
    case 'text':
      return value;
    case 'flag':
      return value === true;
    case 'count':
      return value;
    case 'limit':
      return typeof value === 'number' ? value : '';
    case 'links':
      return toLinks(value);
  }
}

/** The form values of the settings the API answered; a key the page does not know is left out. */
export function toFormValues(settings: readonly SettingView[]): SettingsFormValues {
  const values = emptyFormValues();
  for (const setting of settings) {
    const meta = settingMeta(setting.key);
    if (meta) writePath(values, meta.key, toFormValue(meta.kind, setting.value));
  }
  return values;
}

/** Only the keys whose parsed value differs from the effective one: the save sends nothing else. */
export function changedValues(data: SettingsFormData, settings: readonly SettingView[]): Record<string, unknown> {
  const changed: Record<string, unknown> = {};
  for (const setting of settings) {
    const meta = settingMeta(setting.key);
    if (!meta) continue;
    const next = toApiValue(meta.kind, readPath(data, meta.key));
    const current = toApiValue(meta.kind, toFormValue(meta.kind, setting.value));
    if (JSON.stringify(next) !== JSON.stringify(current)) changed[meta.key] = next;
  }
  return changed;
}

/** A setting's default in words, for the hint under its field. */
export function describeDefault(kind: SettingKind, value: unknown): string {
  const formValue = toFormValue(kind, value);
  switch (kind) {
    case 'text':
      return formValue === '' ? 'empty' : `“${String(formValue)}”`;
    case 'flag':
      return formValue ? 'on' : 'off';
    case 'count':
      return typeof formValue === 'number' ? number(formValue) : 'none';
    case 'limit':
      return typeof formValue === 'number' ? number(formValue) : 'no limit';
    case 'links': {
      const links = formValue as FormLink[];
      return links.length === 0 ? 'no links' : `${links.length} link${links.length === 1 ? '' : 's'}`;
    }
  }
}

/** The server's message names the key first (`site.name must be …`); the field shows it without the key. */
export function fieldMessage(key: string, message: string): string {
  const rest = message.startsWith(`${key} `) ? message.slice(key.length + 1) : message;
  return rest.charAt(0).toUpperCase() + rest.slice(1);
}
