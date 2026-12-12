import { Typography } from 'antd';
import { useAuthStore } from '../../../shared/auth/authStore';
import { useSeriesReadingProgress } from '../api';
import type { PublicLesson, PublicSeries } from '../types';

function useSeriesProgress(seriesSlug: string) {
  const signedIn = useAuthStore((s) => s.user !== null);
  const progress = useSeriesReadingProgress(seriesSlug, signedIn);
  return signedIn ? progress.data : undefined;
}

/**
 * The progress slot of one Lesson on the Series page (CMS-04, filled by CMS-14): a check mark when the signed-in Member
 * has read it. Every slot shares the one Reading progress call of the Series; guests see nothing and send nothing.
 */
export function LessonProgressSlot({ lesson, seriesSlug }: { lesson: PublicLesson; seriesSlug: string }) {
  const progress = useSeriesProgress(seriesSlug);
  if (!progress?.items.some((item) => item.postSlug === lesson.slug)) return null;
  return (
    <Typography.Text type="success">
      <span aria-hidden="true">✓ </span>Read
    </Typography.Text>
  );
}

/**
 * The summary slot of the Series page (CMS-14): "n of m read" for the signed-in Member, m being the Published Lessons.
 * Guests see nothing.
 */
export function SeriesProgressSummarySlot({ series }: { series: PublicSeries }) {
  const progress = useSeriesProgress(series.slug);
  if (!progress || series.lessons.length === 0) return null;
  const read = Math.min(progress.total, series.lessons.length);
  return (
    <Typography.Paragraph type="secondary" style={{ marginTop: 12 }}>
      {read} of {series.lessons.length} read
    </Typography.Paragraph>
  );
}
