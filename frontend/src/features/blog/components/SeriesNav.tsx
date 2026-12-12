import { Card, Space, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { postPath, seriesPath, type PublicPost } from '../types';

/**
 * The `series` slot of the Post page (CMS-04): "Lesson n of m" of the Post's Series, linked to the Series page, with the
 * previous and the next Published Lesson. Nothing when the Post is in no Series.
 */
export function SeriesNav({ post }: { post: PublicPost }) {
  const series = post.series;
  if (!series) return null;
  return (
    <nav aria-label="Series" style={{ margin: '16px 0' }}>
      <Card size="small">
        <Typography.Text strong>
          Lesson {series.position} of {series.total}
        </Typography.Text>
        {' in '}
        <Link to={seriesPath(series.slug)}>{series.title}</Link>
        {(series.previous || series.next) && (
          <Space size="large" wrap style={{ display: 'flex', marginTop: 8 }}>
            {series.previous && (
              <Link to={postPath(series.previous.slug)} rel="prev">
                ← Previous: {series.previous.title}
              </Link>
            )}
            {series.next && (
              <Link to={postPath(series.next.slug)} rel="next">
                Next: {series.next.title} →
              </Link>
            )}
          </Space>
        )}
      </Card>
    </nav>
  );
}
