import { hasPerm, type AuthUser } from '../../shared/auth/authStore';
import { EDIT_WINDOW_MS, REPLIES_PAGE_SIZE, type ReplyView, type ThreadView } from './types';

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
