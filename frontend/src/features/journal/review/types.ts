import type { components } from '../../../shared/types/api';

/**
 * The Review of a Trade (`getTradeReview`): every field empty and `reviewedAt` null when none is written; the Trade's
 * Mistakes with their cost either way. `lessonPostUnavailable` is true when the linked Post is no longer published.
 */
export type TradeReview = components['schemas']['TradeReviewView'];
export type SaveTradeReviewRequest = components['schemas']['SaveTradeReviewRequest'];
export type LessonPost = components['schemas']['LessonPostView'];
export type PlanFollowed = SaveTradeReviewRequest['planFollowed'];
/** One Post found by the public search (`searchSite`, `scope=posts`). */
export type PostHit = components['schemas']['SearchPostHit'];
export type SiteSearchResult = components['schemas']['SiteSearchResult'];
/** A Published Post read by its slug (`viewPublicPost`), for its id. */
export type PublicPost = components['schemas']['PublicPost'];

export const PLAN_FOLLOWED: readonly { value: PlanFollowed; label: string }[] = [
  { value: 'YES', label: 'Yes' },
  { value: 'PARTLY', label: 'Partly' },
  { value: 'NO', label: 'No' },
];

/**
 * The lesson Post as the form holds it: the id is what is saved; the slug and title are shown while the Post is
 * published (absent when it no longer is).
 */
export interface LessonPostChoice {
  id: string;
  slug?: string;
  title?: string;
}
