import { Alert, Empty, List, Pagination, Tabs, Typography } from 'antd';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { threadPath } from '../../threadRules';
import { useMemberForumActivity, useMemberForumSummary } from '../api';
import {
  ACTIVITY_PAGE_SIZE,
  ACTIVITY_TABS,
  DEFAULT_ACTIVITY_TAB,
  type ActivityItem,
  type ActivityKind,
} from '../types';

const EMPTY: Record<ActivityKind, string> = {
  THREADS: 'No threads yet.',
  REPLIES: 'No replies yet.',
  REACTED: 'No reactions received yet.',
  ACCEPTED: 'No accepted answers yet.',
};

function plural(count: number, one: string, many: string): string {
  return `${count} ${count === 1 ? one : many}`;
}

/** The address of an item: the thread, or the reply's anchor on it. */
function activityLink(item: ActivityItem): string {
  const path = threadPath(item.threadNumber, item.threadSlug);
  return item.replyNumber == null ? path : `${path}#reply-${item.replyNumber}`;
}

function ActivityRow({ item }: { item: ActivityItem }) {
  const what = item.replyNumber == null ? 'Thread' : `Reply #${item.replyNumber} in`;
  return (
    <List.Item>
      <List.Item.Meta
        title={
          <span>
            {what} <Link to={activityLink(item)}>{item.threadTitle}</Link>
          </span>
        }
        description={
          <>
            <Typography.Paragraph type="secondary" style={{ marginBottom: 4 }}>
              {item.excerpt}
            </Typography.Paragraph>
            <Typography.Text type="secondary">
              {new Date(item.createdAt).toLocaleDateString('en-GB', { dateStyle: 'long' })} ·{' '}
              {plural(item.reactionCount, 'reaction', 'reactions')}
            </Typography.Text>
          </>
        }
      />
    </List.Item>
  );
}

function ActivityList({
  handle,
  kind,
  page,
  onPage,
}: {
  handle: string;
  kind: ActivityKind;
  page: number;
  onPage: (page: number) => void;
}) {
  const list = useMemberForumActivity(handle, kind, page - 1);
  if (list.isPending) return <PageSpinner />;
  if (list.isError) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={list.error instanceof ApiError ? list.error.message : errorMessage(undefined)}
      />
    );
  }
  if (list.data.items.length === 0) return <Empty description={EMPTY[kind]} />;
  return (
    <>
      <List
        dataSource={list.data.items}
        rowKey={(item) => `${item.threadNumber}-${item.replyNumber ?? 0}`}
        renderItem={(item) => <ActivityRow item={item} />}
      />
      <Pagination
        current={page}
        pageSize={ACTIVITY_PAGE_SIZE}
        total={list.data.total}
        hideOnSinglePage
        showSizeChanger={false}
        onChange={onPage}
        style={{ marginTop: 16 }}
      />
    </>
  );
}

/**
 * FRM-13: a member's forum activity on `/members/<handle>`: a summary line of the counts and one tab per list, the tab
 * and the page kept in the address (`?tab=`, `?page=`). Hidden posts never reach the page; every text is plain text.
 */
export function MemberActivityTabs({ handle }: { handle: string }) {
  const [params, setParams] = useSearchParams();
  const tab = ACTIVITY_TABS.find((t) => t.tab === params.get('tab')) ?? DEFAULT_ACTIVITY_TAB;
  const page = Math.max(1, Number.parseInt(params.get('page') ?? '1', 10) || 1);
  const summary = useMemberForumSummary(handle);

  function show(nextTab: string, nextPage: number) {
    const search = new URLSearchParams();
    if (nextTab !== DEFAULT_ACTIVITY_TAB.tab) search.set('tab', nextTab);
    if (nextPage > 1) search.set('page', String(nextPage));
    setParams(search);
  }

  return (
    <section aria-labelledby="forum-activity" style={{ marginTop: 24 }}>
      <Typography.Title level={3} id="forum-activity">
        Forum activity
      </Typography.Title>
      {summary.data && (
        <Typography.Paragraph type="secondary">
          {plural(summary.data.threads, 'thread', 'threads')} · {plural(summary.data.replies, 'reply', 'replies')} ·{' '}
          {plural(summary.data.reactionsReceived.total, 'reaction received', 'reactions received')} ·{' '}
          {plural(summary.data.acceptedAnswers, 'accepted answer', 'accepted answers')}
        </Typography.Paragraph>
      )}
      <Tabs
        activeKey={tab.tab}
        onChange={(key) => show(key, 1)}
        items={ACTIVITY_TABS.map((t) => ({
          key: t.tab,
          label: t.label,
          children:
            t.tab === tab.tab ? (
              <ActivityList handle={handle} kind={t.kind} page={page} onPage={(next) => show(t.tab, next)} />
            ) : null,
        }))}
      />
    </section>
  );
}
