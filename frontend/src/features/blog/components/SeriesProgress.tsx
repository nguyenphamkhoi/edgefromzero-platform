import type { PublicLesson, PublicSeries } from '../types';

/**
 * The progress slot of one Lesson on the Series page (CMS-04, hand-over to CMS-14): CMS-14 shows whether the Member has
 * read it. Renders nothing for guests and until CMS-14 fills it; CMS-04 reads no progress data.
 */
// eslint-disable-next-line @typescript-eslint/no-unused-vars
export function LessonProgressSlot(_props: { lesson: PublicLesson }) {
  return null;
}

/**
 * The summary slot of the Series page ("n of m read", CMS-14). Renders nothing for guests and until CMS-14 fills it.
 */
// eslint-disable-next-line @typescript-eslint/no-unused-vars
export function SeriesProgressSummarySlot(_props: { series: PublicSeries }) {
  return null;
}
