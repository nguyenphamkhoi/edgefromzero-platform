import { Alert, Empty, Typography } from 'antd';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { usePublicPosts } from '../api';
import { Pager } from '../components/Pager';
import { PostList } from '../components/PostList';
import { POSTS_PAGE_SIZE } from '../types';
import { usePageParam } from '../usePageParam';

/** `/posts/` (CMS-12): every Published Post, newest first, 20 a page (`?page=2` from the second page on). */
export function PostListPage() {
  usePageTitle('All posts');
  const { page, show } = usePageParam();
  const posts = usePublicPosts(page - 1, POSTS_PAGE_SIZE);

  return (
    <section style={{ maxWidth: 760, margin: '0 auto' }}>
      <Typography.Title level={1}>All posts</Typography.Title>
      {posts.isPending && <PageSpinner />}
      {posts.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={posts.error instanceof ApiError ? posts.error.message : errorMessage(undefined)}
        />
      )}
      {posts.data && posts.data.items.length === 0 && <Empty description="No posts yet." />}
      {posts.data && posts.data.items.length > 0 && (
        <>
          <PostList posts={posts.data.items} />
          <Pager page={page} pageSize={POSTS_PAGE_SIZE} total={posts.data.total} onChange={show} />
        </>
      )}
    </section>
  );
}
