import { Alert, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { usePublicPosts } from '../api';
import { PostList } from '../components/PostList';
import { HOME_POSTS, postPath } from '../types';

/** `/` (CMS-12): the five newest Published Posts, a "Read the latest" link to the newest and a link to all posts. */
export function HomePage() {
  usePageTitle('Home');
  const posts = usePublicPosts(0, HOME_POSTS);
  const latest = posts.data?.items[0];

  return (
    <section style={{ maxWidth: 760, margin: '0 auto' }}>
      <Typography.Title level={1}>EdgeFromZero</Typography.Title>
      <Typography.Paragraph>Building a trading system from zero, one honest step at a time.</Typography.Paragraph>
      {latest && (
        <Typography.Paragraph strong>
          <Link to={postPath(latest.slug)}>Read the latest →</Link>
        </Typography.Paragraph>
      )}
      <Typography.Title level={2} style={{ marginTop: 32 }}>
        Latest posts
      </Typography.Title>
      {posts.isPending && <PageSpinner />}
      {posts.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={posts.error instanceof ApiError ? posts.error.message : errorMessage(undefined)}
        />
      )}
      {posts.data && posts.data.items.length === 0 && <Typography.Paragraph>No posts yet.</Typography.Paragraph>}
      {posts.data && posts.data.items.length > 0 && (
        <>
          <PostList posts={posts.data.items} />
          <Link to="/posts/">All posts</Link>
        </>
      )}
    </section>
  );
}
