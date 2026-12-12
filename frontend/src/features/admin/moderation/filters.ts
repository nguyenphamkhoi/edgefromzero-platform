import type { HiddenQuery, QueueKind, QueueQuery, QueueReason, QueueSort, QueueTargetType } from './types';

// ADM-04: the tab and every filter live in the URL query, so a filtered view can be reloaded and shared. Each tab has
// its own keys, so switching tabs keeps the other tabs' filters.

export type ModerationTab = 'queue' | 'hidden' | 'muted';

/** The queue filters as the URL holds them; `page` and `size` are added by the tab. */
export type QueueFilters = Omit<QueueQuery, 'page' | 'size'>;
export type HiddenFilters = Omit<HiddenQuery, 'page' | 'size'>;
export type HiddenTargetType = 'THREAD' | 'REPLY';

const TABS: readonly ModerationTab[] = ['queue', 'hidden', 'muted'];
const REASONS: readonly QueueReason[] = ['SPAM', 'ABUSE', 'OFF_TOPIC', 'OTHER'];
const TARGET_TYPES: readonly QueueTargetType[] = ['THREAD', 'REPLY', 'MEMBER'];
const HIDDEN_TYPES: readonly HiddenTargetType[] = ['THREAD', 'REPLY'];
const KINDS: readonly QueueKind[] = ['REPORT', 'PENDING_APPROVAL'];
const SORTS: readonly QueueSort[] = ['oldest', 'mostReported'];

/** The URL keys of each filter. */
export const QUEUE_KEYS = ['reason', 'targetType', 'kind', 'minReports', 'from', 'to', 'sort'] as const;
export const HIDDEN_KEYS = { targetType: 'hiddenType', q: 'hiddenQ' } as const;
export const MUTE_QUERY_KEY = 'muteQ';

function oneOf<T extends string>(values: readonly T[], value: string | null): T | undefined {
  return values.find((candidate) => candidate === value);
}

function instant(value: string | null): string | undefined {
  return value && !Number.isNaN(Date.parse(value)) ? value : undefined;
}

function text(value: string | null): string | undefined {
  const trimmed = value?.trim();
  return trimmed ? trimmed : undefined;
}

/** The tab named by `?tab=`; the queue for anything else. */
export function readTab(params: URLSearchParams): ModerationTab {
  return oneOf(TABS, params.get('tab')) ?? 'queue';
}

/** The queue filters of the URL; a value the server would refuse is left out. */
export function readQueueFilters(params: URLSearchParams): QueueFilters {
  const minReports = Number(params.get('minReports'));
  return {
    reason: oneOf(REASONS, params.get('reason')),
    targetType: oneOf(TARGET_TYPES, params.get('targetType')),
    kind: oneOf(KINDS, params.get('kind')),
    minReports: Number.isInteger(minReports) && minReports >= 1 ? minReports : undefined,
    from: instant(params.get('from')),
    to: instant(params.get('to')),
    sort: oneOf(SORTS, params.get('sort')),
  };
}

export function readHiddenFilters(params: URLSearchParams): HiddenFilters {
  return {
    targetType: oneOf(HIDDEN_TYPES, params.get(HIDDEN_KEYS.targetType)),
    q: text(params.get(HIDDEN_KEYS.q)),
  };
}

export function readMuteQuery(params: URLSearchParams): string | undefined {
  return text(params.get(MUTE_QUERY_KEY));
}

/** A copy of `params` with each given key set, or removed when its value is empty. */
export function withParams(
  params: URLSearchParams,
  values: Record<string, string | number | null | undefined>,
): URLSearchParams {
  const next = new URLSearchParams(params);
  for (const [key, value] of Object.entries(values)) {
    if (value === undefined || value === null || value === '') next.delete(key);
    else next.set(key, String(value));
  }
  return next;
}
