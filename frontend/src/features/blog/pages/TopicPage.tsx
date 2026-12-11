import { Alert, Typography } from 'antd';
import { useParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useTopicPosts } from '../api';
import { Pager } from '../components/Pager';
import { PostList } from '../components/PostList';
import { POSTS_PAGE_SIZE } from '../types';
import { usePageParam } from '../usePageParam';
import { NotFoundPage } from './NotFoundPage';

function postCount(total: number): string {
  return total === 1 ? '1 post' : `${total} posts`;
}

/**
 * `/topics/<slug>/` (CMS-05): the Published Posts of one Topic, newest first, 20 a page. An unknown Topic, or one with
 * no Published Post, is the not-found page.
 */
export function TopicPage() {
  const { slug = '' } = useParams();
  const { page, show } = usePageParam();
  const posts = useTopicPosts(slug, page - 1, POSTS_PAGE_SIZE);
  usePageTitle(posts.data ? `Topic: ${posts.data.topic.name}` : 'Topic');

  if (posts.isPending) return <PageSpinner />;
  if (posts.isError) {
    if (posts.error instanceof ApiError && posts.error.status === 404) return <NotFoundPage />;
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={posts.error instanceof ApiError ? posts.error.message : errorMessage(undefined)}
      />
    );
  }
  const data = posts.data;
  return (
    <section style={{ maxWidth: 760, margin: '0 auto' }}>
      <Typography.Title level={1} style={{ marginBottom: 4 }}>
        Topic: {data.topic.name}
      </Typography.Title>
      <Typography.Paragraph type="secondary">{postCount(data.total)}</Typography.Paragraph>
      <PostList posts={data.items} />
      <Pager page={page} pageSize={POSTS_PAGE_SIZE} total={data.total} onChange={show} />
    </section>
  );
}
