import { Alert, Empty, Typography } from 'antd';
import { useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { usePublicPosts } from '../api';
import { Pager } from '../components/Pager';
import { PostList } from '../components/PostList';
import { POSTS_PAGE_SIZE } from '../types';

/** `/posts/` (CMS-12): every Published Post, newest first, 20 a page (`?page=2` from the second page on). */
export function PostListPage() {
  usePageTitle('All posts');
  const [params, setParams] = useSearchParams();
  const page = Math.max(1, Number.parseInt(params.get('page') ?? '1', 10) || 1);
  const posts = usePublicPosts(page - 1, POSTS_PAGE_SIZE);

  function show(next: number) {
    setParams(next === 1 ? {} : { page: String(next) });
    window.scrollTo?.(0, 0);
  }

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
