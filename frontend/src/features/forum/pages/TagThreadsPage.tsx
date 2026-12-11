import { Alert, Empty, List, Pagination, Tabs, Typography } from 'antd';
import { useEffect } from 'react';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useForumTags, useThreads } from '../api';
import { THREADS_PAGE_SIZE, type ThreadSort } from '../types';
import { ThreadRow } from './CategoryPage';

const TABS: { key: ThreadSort; label: string }[] = [
  { key: 'latest', label: 'Latest' },
  { key: 'unanswered', label: 'Unanswered' },
];

/** FRM-02: `/forum/tag/<slug>`, the threads of every Category that carry the Tag, with the sort tabs and the pager. */
export function TagThreadsPage() {
  const { slug = '' } = useParams();
  const location = useLocation();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const sort: ThreadSort = params.get('sort') === 'unanswered' ? 'unanswered' : 'latest';
  const page = Math.max(1, Number.parseInt(params.get('page') ?? '1', 10) || 1);
  const tags = useForumTags();
  const tag = tags.data?.find((t) => t.slug === slug);
  const threads = useThreads({ tag: slug, sort, page: page - 1 });
  usePageTitle(tag ? `Tag: ${tag.name}` : 'Forum');

  // Forum addresses have no trailing slash (Phase 2 decision 16).
  useEffect(() => {
    if (location.pathname.endsWith('/')) {
      navigate({ pathname: location.pathname.replace(/\/+$/, ''), search: location.search }, { replace: true });
    }
  }, [location.pathname, location.search, navigate]);

  function show(next: { sort?: ThreadSort; page?: number }) {
    const nextSort = next.sort ?? sort;
    const nextPage = next.page ?? 1;
    const search = new URLSearchParams();
    if (nextSort !== 'latest') search.set('sort', nextSort);
    if (nextPage > 1) search.set('page', String(nextPage));
    setParams(search);
  }

  if (threads.error instanceof ApiError && threads.error.code === 'TAG_NOT_FOUND') {
    return (
      <>
        <Typography.Title level={2}>Tag not found</Typography.Title>
        <Typography.Paragraph>
          {errorMessage('TAG_NOT_FOUND')} <Link to="/forum">Back to the forum</Link>
        </Typography.Paragraph>
      </>
    );
  }

  return (
    <>
      <Typography.Text type="secondary">
        <Link to="/forum">Forum</Link>
      </Typography.Text>
      <Typography.Title level={2} style={{ marginTop: 4 }}>
        Tag: {tag?.name ?? slug}
      </Typography.Title>
      <Tabs
        activeKey={sort}
        onChange={(key) => show({ sort: key === 'unanswered' ? 'unanswered' : 'latest' })}
        items={TABS.map((tab) => ({ key: tab.key, label: tab.label }))}
      />
      {threads.isPending && <PageSpinner />}
      {threads.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={threads.error instanceof ApiError ? threads.error.message : errorMessage(undefined)}
        />
      )}
      {threads.data && threads.data.items.length === 0 && (
        <Empty description={sort === 'unanswered' ? 'No unanswered threads.' : 'No threads with this tag yet.'} />
      )}
      {threads.data && threads.data.items.length > 0 && (
        <>
          <List
            itemLayout="vertical"
            dataSource={threads.data.items}
            rowKey={(thread) => thread.number}
            renderItem={(thread) => <ThreadRow thread={thread} />}
          />
          <Pagination
            current={page}
            pageSize={THREADS_PAGE_SIZE}
            total={threads.data.total}
            hideOnSinglePage
            showSizeChanger={false}
            onChange={(next) => show({ page: next })}
            style={{ marginTop: 16 }}
          />
        </>
      )}
    </>
  );
}
