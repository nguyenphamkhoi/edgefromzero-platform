import { replyPage, threadPath } from './threadRules';
import type { FirstUnread, ReadState } from './types';

/** How often the thread page repeats its "seen" ping while the tab is visible (FRM-15 §6, plan decision 21). */
export const SEEN_INTERVAL_MS = 60_000;

/** The address of a reply on a given page: `/forum/t/<n>/<slug>?page=<p>#reply-<k>`, `page` from 1. */
export function unreadPath(number: number, slug: string, replyNumber: number, page: number): string {
  return `${threadPath(number, slug)}?page=${page}#reply-${replyNumber}`;
}

/** The thread header's jump link: the server's first Unread Reply, whose `page` counts from 0. */
export function firstUnreadPath(number: number, slug: string, firstUnread: FirstUnread): string {
  return unreadPath(number, slug, firstUnread.number, firstUnread.page + 1);
}

/**
 * A list row's jump link, for a thread opened before that has Unread Replies: the reply after the read position, on
 * the page its number gives. A row has no exact page (a hidden reply before it moves it to an earlier page, as with
 * FRM-04's reply links); the thread header's link is exact. Null when there is nothing to jump to.
 */
export function rowUnreadPath(number: number, slug: string, readState: ReadState | null | undefined): string | null {
  if (readState?.lastReadNumber == null || readState.unreadCount < 1) return null;
  const next = readState.lastReadNumber + 1;
  return unreadPath(number, slug, next, replyPage(next));
}

/** The badge text of a row: "3 new"; null when nothing is unread. */
export function unreadLabel(unreadCount: number): string | null {
  return unreadCount > 0 ? `${unreadCount} new` : null;
}
