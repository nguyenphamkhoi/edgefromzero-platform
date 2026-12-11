import { hasPerm, type AuthUser } from '../../shared/auth/authStore';
import { EDIT_WINDOW_MS, type ThreadView } from './types';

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
