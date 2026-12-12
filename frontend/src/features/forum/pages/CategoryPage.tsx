import { Alert, Button, Empty, List, Pagination, Select, Space, Tabs, Tag, Typography } from 'antd';
import { useEffect } from 'react';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { Can } from '../../../shared/auth/Can';
import { hasPerm, useAuthStore } from '../../../shared/auth/authStore';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useForumCategories, useForumTags, useThreads } from '../api';
import { AuthorName } from '../components/AuthorName';
import { TagChips } from '../components/TagChips';
import { WatchControl } from '../components/WatchControl';
import { THREAD_PERIODS, threadPeriod } from '../reactions';
import { JumpToUnreadLink, UnreadBadge } from '../components/UnreadBadge';
import { replies, threadPath, views } from '../threadRules';
import { THREADS_PAGE_SIZE, type ThreadListItem, type ThreadPeriod, type ThreadSort } from '../types';

const TABS: { key: ThreadSort; label: string }[] = [
  { key: 'latest', label: 'Latest' },
  { key: 'unanswered', label: 'Unanswered' },
  { key: 'top', label: 'Top' },
];

function threadSort(value: string | null): ThreadSort {
  return TABS.find((tab) => tab.key === value)?.key ?? 'latest';
}

/** One thread of a list; FRM-02's `TagThreadsPage` shows the same rows. */
export function ThreadRow({ thread }: { thread: ThreadListItem }) {
  return (
    <List.Item
      extra={
        <Typography.Text type="secondary">
          {replies(thread.replyCount)} · {views(thread.viewCount)}
        </Typography.Text>
      }
    >
      <List.Item.Meta
        title={
          <Space size="small" wrap>
            <Link to={threadPath(thread.number, thread.slug)}>{thread.title}</Link>
            <UnreadBadge thread={thread} />
            {thread.pinned !== 'NONE' && <Tag color="gold">Pinned</Tag>}
            {thread.locked && <Tag>Locked</Tag>}
            {thread.solved && <Tag color="green">Solved</Tag>}
            <TagChips tags={thread.tags} />
          </Space>
        }
        description={
          <span>
            <AuthorName author={thread.author} /> · last activity {new Date(thread.lastReplyAt).toLocaleString()}{' '}
            <JumpToUnreadLink thread={thread} />
          </span>
        }
      />
    </List.Item>
  );
}

/**
 * FRM-03: `/forum/c/<slug>`, a Category's threads in tabs, 20 a page; "New thread" for members who may write. FRM-06: the
 * Top tab (`?sort=top&period=`) with its period select.
 */
export function CategoryPage() {
  const { slug = '' } = useParams();
  const location = useLocation();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const sort = threadSort(params.get('sort'));
  const period = threadPeriod(params.get('period'));
  const page = Math.max(1, Number.parseInt(params.get('page') ?? '1', 10) || 1);
  // FRM-02: the tag filter lives in the address as `?tag=<slug>`.
  const tag = params.get('tag') ?? '';
  const user = useAuthStore((s) => s.user);
  const categories = useForumCategories();
  const category = categories.data?.find((c) => c.slug === slug);
  const tags = useForumTags();
  const threads = useThreads({ category: slug, tag, sort, ...(sort === 'top' ? { period } : {}), page: page - 1 });
  usePageTitle(category?.name ?? 'Forum');

  // Forum addresses have no trailing slash (Phase 2 decision 16).
  useEffect(() => {
    if (location.pathname.endsWith('/')) {
      navigate({ pathname: location.pathname.replace(/\/+$/, ''), search: location.search }, { replace: true });
    }
  }, [location.pathname, location.search, navigate]);

  function show(next: { sort?: ThreadSort; period?: ThreadPeriod; page?: number; tag?: string }) {
    const nextSort = next.sort ?? sort;
    const nextPeriod = next.period ?? period;
    const nextPage = next.page ?? 1;
    const nextTag = next.tag ?? tag;
    const search = new URLSearchParams();
    if (nextTag) search.set('tag', nextTag);
    if (nextSort !== 'latest') search.set('sort', nextSort);
    if (nextSort === 'top' && nextPeriod !== 'week') search.set('period', nextPeriod);
    if (nextPage > 1) search.set('page', String(nextPage));
    setParams(search);
  }

  const staffOnly = category?.whoCanStart === 'STAFF';
  const mayStart = !staffOnly || hasPerm(user, 'FORUM_MODERATE');
  const notFound = threads.error instanceof ApiError && threads.error.code === 'CATEGORY_NOT_FOUND';

  if (notFound) {
    return (
      <>
        <Typography.Title level={2}>Category not found</Typography.Title>
        <Typography.Paragraph>
          {errorMessage('CATEGORY_NOT_FOUND')} <Link to="/forum">Back to the forum</Link>
        </Typography.Paragraph>
      </>
    );
  }

  return (
    <>
      <Space style={{ width: '100%', justifyContent: 'space-between' }} align="start">
        <div>
          <Typography.Text type="secondary">
            <Link to="/forum">Forum</Link>
          </Typography.Text>
          <Typography.Title level={2} style={{ marginTop: 4 }}>
            {category?.name ?? slug}
          </Typography.Title>
          {category?.description && <Typography.Paragraph>{category.description}</Typography.Paragraph>}
          {category && <WatchControl category={category.slug} />}
        </div>
        {category && mayStart && (
          <Can perm="FORUM_PARTICIPATE">
            <Button type="primary" onClick={() => navigate(`/forum/new?category=${encodeURIComponent(category.slug)}`)}>
              New thread
            </Button>
          </Can>
        )}
      </Space>
      <Tabs
        activeKey={sort}
        onChange={(key) => show({ sort: threadSort(key) })}
        items={TABS.map((tab) => ({ key: tab.key, label: tab.label }))}
        tabBarExtraContent={
          <Space size="small">
            <Select
              aria-label="Filter by tag"
              placeholder="Filter by tag"
              allowClear
              showSearch={{ optionFilterProp: 'label' }}
              value={tag || undefined}
              onChange={(value?: string) => show({ tag: value ?? '' })}
              options={(tags.data ?? []).map((t) => ({ value: t.slug, label: t.name }))}
              style={{ minWidth: 180 }}
            />
            {sort === 'top' && (
              <Select
                aria-label="Period"
                value={period}
                onChange={(value) => show({ period: value })}
                options={THREAD_PERIODS.map((p) => ({ value: p.value, label: p.label }))}
                style={{ minWidth: 130 }}
              />
            )}
          </Space>
        }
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
        <Empty
          description={
            sort === 'unanswered' ? 'No unanswered threads.' : tag ? 'No threads with this tag.' : 'No threads yet.'
          }
        />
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
