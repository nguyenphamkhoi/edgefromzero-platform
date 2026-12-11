import { Alert, Empty, Tag, Typography } from 'antd';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { usePublicSeries } from '../api';
import { ReadingMeta } from '../components/ReadingMeta';
import { LessonProgressSlot, SeriesProgressSummarySlot } from '../components/SeriesProgress';
import { postPath, type PublicSeries } from '../types';
import { NotFoundPage } from './NotFoundPage';

const STATUS_LABELS: Record<PublicSeries['status'], string> = { ongoing: 'Ongoing', completed: 'Completed' };

/**
 * `/series/<slug>/` (CMS-04): a Series with its Published Lessons in order, a progress slot per Lesson and one summary
 * slot (both filled by CMS-14). An unknown Slug is the not-found page.
 */
export function SeriesPage() {
  const { slug = '' } = useParams();
  const series = usePublicSeries(slug);
  usePageTitle(series.data?.title ?? 'Series');

  if (series.isPending) return <PageSpinner />;
  if (series.isError) {
    if (series.error instanceof ApiError && series.error.status === 404) return <NotFoundPage />;
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={series.error instanceof ApiError ? series.error.message : errorMessage(undefined)}
      />
    );
  }
  const data = series.data;
  return (
    <section style={{ maxWidth: 760, margin: '0 auto' }}>
      <header>
        <Typography.Title level={1} style={{ marginBottom: 8 }}>
          {data.title}
        </Typography.Title>
        <Tag color={data.status === 'completed' ? 'green' : 'blue'}>{STATUS_LABELS[data.status]}</Tag>
        {data.description && <Typography.Paragraph style={{ marginTop: 12 }}>{data.description}</Typography.Paragraph>}
        <SeriesProgressSummarySlot series={data} />
      </header>
      {data.lessons.length === 0 ? (
        <Empty description="The first lesson is on its way." />
      ) : (
        <ol style={{ listStyle: 'none', margin: '24px 0 0', padding: 0 }}>
          {data.lessons.map((lesson) => (
            <li key={lesson.slug} style={{ margin: '0 0 24px' }}>
              <article>
                <Typography.Text type="secondary">Lesson {lesson.position}</Typography.Text>
                <Typography.Title level={3} style={{ margin: '4px 0' }}>
                  <Link to={postPath(lesson.slug)}>{lesson.displayTitle}</Link>
                </Typography.Title>
                <ReadingMeta publishedAt={lesson.publishedAt} readingMinutes={lesson.readingMinutes} />
                <Typography.Paragraph style={{ margin: '8px 0' }}>{lesson.excerpt}</Typography.Paragraph>
                <LessonProgressSlot lesson={lesson} seriesSlug={data.slug} />
              </article>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}
