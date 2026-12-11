import { Alert, Card, Empty, Space, Tag, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useForumCategories } from '../api';
import type { ForumCategory } from '../types';

function threadCount(count: number): string {
  return count === 1 ? '1 thread' : `${count} threads`;
}

function CategoryCard({ category }: { category: ForumCategory }) {
  const latest = category.latest;
  return (
    <Card
      size="small"
      style={{ borderLeft: `6px solid ${category.colour}` }}
      title={
        <Space>
          <Link to={`/forum/c/${category.slug}`}>{category.name}</Link>
          {category.qaMode && <Tag color="blue">Q&amp;A</Tag>}
        </Space>
      }
      extra={<Typography.Text type="secondary">{threadCount(category.threadCount)}</Typography.Text>}
    >
      {category.description && <Typography.Paragraph>{category.description}</Typography.Paragraph>}
      {latest ? (
        <Typography.Text type="secondary">
          Latest: <Link to={`/forum/t/${latest.number}/${latest.slug}`}>{latest.title}</Link>,{' '}
          {new Date(latest.lastReplyAt).toLocaleString()}
        </Typography.Text>
      ) : (
        <Typography.Text type="secondary">No threads yet.</Typography.Text>
      )}
    </Card>
  );
}

/** FRM-01: `/forum`, one card per Category in the server's order (position, then name). */
export function ForumHomePage() {
  usePageTitle('Forum');
  const { data, isPending, isError, error } = useForumCategories();

  return (
    <>
      <Typography.Title level={2}>Forum</Typography.Title>
      {isPending && <PageSpinner />}
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
        />
      )}
      {data && data.length === 0 && <Empty description="No categories yet." />}
      {data && data.length > 0 && (
        <Space orientation="vertical" size="middle" style={{ width: '100%' }}>
          {data.map((category) => (
            <CategoryCard key={category.id} category={category} />
          ))}
        </Space>
      )}
    </>
  );
}
