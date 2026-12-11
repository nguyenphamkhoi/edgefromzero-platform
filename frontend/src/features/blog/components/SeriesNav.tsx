import type { PublicPost } from '../types';

/**
 * The `series` slot of the Post page (CMS-12): the previous and next Lesson of the Post's Series. CMS-04 fills it; until
 * then it renders nothing.
 */
// eslint-disable-next-line @typescript-eslint/no-unused-vars
export function SeriesNav(_props: { post: PublicPost }) {
  return null;
}
