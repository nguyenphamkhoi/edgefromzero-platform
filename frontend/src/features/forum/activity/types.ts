import type { components } from '../../../shared/types/api';

/** `GET /api/v1/public/forum/members/{handle}/summary` (`getMemberForumSummary`, FRM-13). */
export type MemberForumSummary = components['schemas']['MemberForumSummary'];
/** `GET /api/v1/public/forum/members/{handle}/activity` (`listMemberForumActivity`, FRM-13). */
export type ActivityPage = components['schemas']['ActivityPage'];
export type ActivityItem = components['schemas']['ActivityItem'];

/** The API's `kind` of an activity list. */
export type ActivityKind = 'THREADS' | 'REPLIES' | 'ACCEPTED' | 'REACTED';

/** A tab of the member page: the `?tab=` value, the API's `kind` and the label. */
export interface ActivityTab {
  tab: string;
  kind: ActivityKind;
  label: string;
}

/** The tab shown without `?tab=`. */
export const DEFAULT_ACTIVITY_TAB: ActivityTab = { tab: 'threads', kind: 'THREADS', label: 'Threads' };

/** The tabs of the member page in order. */
export const ACTIVITY_TABS: readonly ActivityTab[] = [
  DEFAULT_ACTIVITY_TAB,
  { tab: 'replies', kind: 'REPLIES', label: 'Replies' },
  { tab: 'reactions', kind: 'REACTED', label: 'Reactions received' },
  { tab: 'accepted', kind: 'ACCEPTED', label: 'Accepted answers' },
];

/** Items per page of an activity list (the API allows up to 50). */
export const ACTIVITY_PAGE_SIZE = 20;
