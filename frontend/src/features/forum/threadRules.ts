import { hasPerm, type AuthUser } from '../../shared/auth/authStore';
import {
  EDIT_WINDOW_MS,
  MAX_THREAD_TAGS,
  REPLIES_PAGE_SIZE,
  type ReplyView,
  type ThreadAuthor,
  type ThreadView,
} from './types';

/** The canonical address of a thread: the number is the key, the slug follows the title (Phase 2 decision 16). */
export function threadPath(number: number, slug: string): string {
  return `/forum/t/${number}/${slug}`;
}

/**
 * Whether the edit button shows: a member who may write edits their own thread within 24 hours of posting it, a holder
 * of `FORUM_MODERATE` any thread. The backend checks again.
 */
export function canEditThread(user: AuthUser | null, thread: ThreadView, now: number): boolean {
  if (!user || !hasPerm(user, 'FORUM_PARTICIPATE')) return false;
  if (hasPerm(user, 'FORUM_MODERATE')) return true;
  if (thread.author?.id !== user.id) return false;
  return now <= Date.parse(thread.createdAt) + EDIT_WINDOW_MS;
}

/** The address of a Tag's thread list (FRM-02). */
export function tagPath(slug: string): string {
  return `/forum/tag/${slug}`;
}

/** The hint under the Tag picker: how many Tags a thread takes, and why the others are disabled once it has them. */
export function tagHint(chosen: number): string {
  return chosen >= MAX_THREAD_TAGS
    ? `A thread takes at most ${MAX_THREAD_TAGS} tags; remove one to choose another.`
    : `Optional: up to ${MAX_THREAD_TAGS} tags.`;
}

export function replies(count: number): string {
  return count === 1 ? '1 reply' : `${count} replies`;
}

export function views(count: number): string {
  return count === 1 ? '1 view' : `${count} views`;
}

/** The address of a reply: the thread's with the reply's anchor (FRM-04). */
export function replyPath(number: number, slug: string, replyNumber: number): string {
  return `${threadPath(number, slug)}#reply-${replyNumber}`;
}

/**
 * The page (from 1) that shows reply `replyNumber` when no reply before it is hidden; the list leaves hidden replies
 * out, so the reply may sit on an earlier page.
 */
export function replyPage(replyNumber: number): number {
  return Math.max(1, Math.ceil(replyNumber / REPLIES_PAGE_SIZE));
}

/**
 * Whether a reply's Edit button shows: its author within 24 hours of posting it, a holder of `FORUM_MODERATE` always;
 * never for a deleted reply. The backend checks again.
 */
export function canEditReply(user: AuthUser | null, reply: ReplyView, now: number): boolean {
  if (!user || reply.deleted || !hasPerm(user, 'FORUM_PARTICIPATE')) return false;
  if (hasPerm(user, 'FORUM_MODERATE')) return true;
  if (reply.author?.id !== user.id) return false;
  return now <= Date.parse(reply.createdAt) + EDIT_WINDOW_MS;
}

/** Whether a reply's Delete button shows: its author only, at any time, while it is not deleted. */
export function canDeleteReply(user: AuthUser | null, reply: ReplyView): boolean {
  return !!user && !reply.deleted && hasPerm(user, 'FORUM_PARTICIPATE') && reply.author?.id === user.id;
}

/**
 * Whether a reply's Accept answer / Unaccept button shows (FRM-07): in a Q&A category, on a reply that is not deleted, for
 * the thread's author who may write and for a holder of `FORUM_MODERATE` (a system thread: Moderators only). A thread
 * whose category left Q&A mode keeps its answer but takes no new marking. The backend checks again (and the mute).
 */
export function canAcceptAnswer(user: AuthUser | null, thread: ThreadView, reply: ReplyView): boolean {
  if (!user || reply.deleted || !thread.category.qaMode) return false;
  if (hasPerm(user, 'FORUM_MODERATE')) return true;
  return hasPerm(user, 'FORUM_PARTICIPATE') && thread.author?.id === user.id;
}

/**
 * Whether the "edited" marker opens the edit history (FRM-09): for the post's author and holders of `FORUM_MODERATE`; a
 * system thread's history for moderators only. Guests and other members see the marker alone. The backend checks again.
 */
export function canReadHistory(user: AuthUser | null, author: ThreadAuthor | null | undefined): boolean {
  if (!user) return false;
  return hasPerm(user, 'FORUM_MODERATE') || (!!author && author.id === user.id);
}
