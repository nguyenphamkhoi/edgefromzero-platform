import type { RefObject } from 'react';
import { hasPerm, type AuthUser } from '../../shared/auth/authStore';

/**
 * FRM-14 (ADR 0012): the defaults of the posting limits the composer hints at. The server reads the real values from the
 * site settings on each post and refuses past them; these only drive the composer's hints.
 */
export const LEVEL_0_LINKS_PER_POST = 2;
/** The lowest trust level that may upload images to the forum. */
export const IMAGES_MIN_LEVEL = 1;

/**
 * The links in editor HTML (`a[href]`), counted as the server counts them in the sanitized body: a Mention's profile link
 * (`a[data-mention]`, FRM-05) is not one.
 */
export function linksIn(html: string): number {
  return (html.match(/<a\s[^>]*>/gi) ?? []).filter((tag) => /\shref\s*=/i.test(tag) && !/\sdata-mention\b/i.test(tag))
    .length;
}

/** Whether the composer offers the image button: a Member of trust level 1 or more, or a holder of `FORUM_MODERATE`. */
export function mayUploadImages(user: AuthUser | null, trustLevel: number | undefined): boolean {
  if (!user) return false;
  if (hasPerm(user, 'FORUM_MODERATE')) return true;
  return trustLevel !== undefined && trustLevel >= IMAGES_MIN_LEVEL;
}

/** Whether the composer shows the remaining links: a trust-level-0 Member without `FORUM_MODERATE`. */
export function showsLinkHint(user: AuthUser | null, trustLevel: number | undefined): boolean {
  return !!user && !hasPerm(user, 'FORUM_MODERATE') && trustLevel === 0;
}

/** The hint under a level-0 composer: the links left and why a link makes the post wait. */
export function linkHint(html: string): string {
  const left = Math.max(0, LEVEL_0_LINKS_PER_POST - linksIn(html));
  const links = left === 1 ? '1 more link' : `${left} more links`;
  return `You can add ${links} to this post. As a new member, a post with a link waits for a Moderator before others see it.`;
}

/** The notice after a post that waits for approval (FRM-14 §6). */
export const PENDING_NOTICE = 'Your post is waiting for a Moderator. Only you can see it until it is approved.';

/** The request field of a filled honeypot; nothing when it is empty, so a person's request carries no `website`. */
export function honeypotField(inputRef: RefObject<HTMLInputElement>): { website?: string } {
  const value = inputRef.current?.value ?? '';
  return value ? { website: value } : {};
}
