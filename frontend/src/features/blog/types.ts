import type { components } from '../../shared/types/api';

/** A Site page for every visitor (`readSitePage`, CMS-18): the stored sanitized HTML as it is. */
export type PublicSitePage = components['schemas']['PublicSitePageView'];

/** The fixed Site pages, in footer order. The footer reads this list, so its links never wait for the API. */
export const SITE_PAGES = [
  { slug: 'about', title: 'About', path: '/about/' },
  { slug: 'privacy', title: 'Privacy policy', path: '/privacy/' },
  { slug: 'terms', title: 'Terms', path: '/terms/' },
] as const;

export type SitePageSlug = (typeof SITE_PAGES)[number]['slug'];

/** A Published Post in a list (`listPublicPosts`, CMS-12). */
export type PostSummary = components['schemas']['PostSummary'];

/** One page of Published Posts, newest first. */
export type PostSummaryPage = components['schemas']['PostSummaryPage'];

/** A Published Post as a guest reads it (`viewPublicPost`, CMS-12). */
export type PublicPost = components['schemas']['PublicPost'];

/** A Series as every visitor reads it (`viewPublicSeries`, CMS-04): its Published Lessons only, in order. */
export type PublicSeries = components['schemas']['PublicSeries'];

/** A Published Lesson on the Series page; `position` is its rank among the Published Lessons. */
export type PublicLesson = components['schemas']['PublicLesson'];

/** "Lesson n of m" on a Post page (CMS-04); absent when the Post is in no Series. */
export type PostSeriesNav = components['schemas']['PostSeriesNav'];

/** Posts a page of `/posts/` shows; the home page shows the newest five. */
export const POSTS_PAGE_SIZE = 20;
export const HOME_POSTS = 5;

/** The canonical address of a Post: the old blog's, with the trailing slash (Phase 2 decision 16). */
export function postPath(slug: string): string {
  return `/posts/${slug}/`;
}

/** A Topic as a Post shows it (CMS-05). */
export type TopicView = components['schemas']['TopicView'];

/** One page of a Topic's Published Posts with the Topic (`listTopicPosts`, CMS-05). */
export type TopicPostPage = components['schemas']['TopicPostPage'];

/** A Published Gotcha titled with its Error text (`listGotchas`, CMS-05). */
export type GotchaEntry = components['schemas']['GotchaEntry'];

/** One page of Published Gotchas, newest first. */
export type GotchaPage = components['schemas']['GotchaPage'];

/** The canonical address of a Topic page, with the trailing slash (Phase 2 decision 16). */
export function topicPath(slug: string): string {
  return `/topics/${slug}/`;
}

/** The address of a Series page, with the trailing slash like every old blog path (CMS-04). */
export function seriesPath(slug: string): string {
  return `/series/${slug}/`;
}

/** A Post the signed-in Member has read (`listMyReadingProgress`, CMS-14). */
export type ReadingProgressItem = components['schemas']['ReadingProgressItem'];

/** One page of the signed-in Member's Reading progress, newest first. */
export type ReadingProgressPage = components['schemas']['ReadingProgressPage'];

/** The Discussion thread under a Published Post (`viewPostDiscussion`, CMS-08); `thread` is null until it exists. */
export type PostDiscussion = components['schemas']['PostDiscussionView'];

/** A Post's Discussion thread: its address, Reply count, lock and the three newest visible Replies, oldest first. */
export type DiscussionThread = components['schemas']['DiscussionThreadView'];

/** A Reply under a Post: plain-text excerpt; `author` is null for a deleted account. */
export type DiscussionReply = components['schemas']['DiscussionReplyView'];
