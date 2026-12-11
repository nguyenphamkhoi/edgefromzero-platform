import { Alert, Button, Radio, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useModerationQueue } from '../api';
import { PendingDecisionButtons } from '../components/PendingDecisionButtons';
import { QueueItemDrawer } from '../components/QueueItemDrawer';
import {
  parseTarget,
  QUEUE_PAGE_SIZE,
  PENDING_DECIDED,
  REASON_LABELS,
  TARGET_TYPE_LABELS,
  type ModerationQueueItem,
  type QueueTargetType,
} from '../types';

type Filter = QueueTargetType | 'ALL';

function QueueContent() {
  const [params, setParams] = useSearchParams();
  const [filter, setFilter] = useState<Filter>('ALL');
  const [page, setPage] = useState(0);
  const [notice, setNotice] = useState<string | null>(null);
  const { data, isFetching, error } = useModerationQueue({
    page,
    size: QUEUE_PAGE_SIZE,
    targetType: filter === 'ALL' ? undefined : filter,
  });
  const selected = parseTarget(params.get('target'));

  const open = (item: ModerationQueueItem) => {
    setNotice(null);
    setParams({ target: `${item.targetType}:${item.targetId}` });
  };
  const close = () => setParams({});

  const columns: ColumnsType<ModerationQueueItem> = [
    {
      title: 'Reported',
      render: (_, item) => (
        <Space>
          <Tag>{TARGET_TYPE_LABELS[item.targetType]}</Tag>
          {item.kind === 'PENDING_APPROVAL' && <Tag color="blue">Waiting for approval</Tag>}
          <Typography.Text>{item.snippet}</Typography.Text>
        </Space>
      ),
    },
    { title: 'Author', render: (_, item) => (item.authorHandle ? `@${item.authorHandle}` : '—') },
    { title: 'Reports', render: (_, item) => (item.kind === 'PENDING_APPROVAL' ? '—' : item.reportCount) },
    {
      title: 'Reasons',
      render: (_, item) => item.reasons.map((reason) => <Tag key={reason}>{REASON_LABELS[reason]}</Tag>),
    },
    { title: 'State', render: (_, item) => (item.hidden ? <Tag color="orange">Hidden</Tag> : null) },
    {
      title: 'First reported',
      dataIndex: 'firstReportedAt',
      render: (value: string) => new Date(value).toLocaleString(),
    },
    {
      title: 'Actions',
      render: (_, item) => (
        <Space wrap>
          <Button size="small" onClick={() => open(item)} aria-label={`Open ${item.snippet}`}>
            Open
          </Button>
          {item.kind === 'PENDING_APPROVAL' && (
            <Can perm="FORUM_MODERATE">
              <PendingDecisionButtons
                targetType={item.targetType}
                targetId={item.targetId}
                label={item.snippet}
                onDecided={(decision) => setNotice(PENDING_DECIDED[decision])}
              />
            </Can>
          )}
        </Space>
      ),
    },
  ];

  return (
    <>
      {notice && (
        <Alert
          type="success"
          role="status"
          showIcon
          closable
          title={notice}
          onClose={() => setNotice(null)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Radio.Group
        aria-label="Target type"
        optionType="button"
        value={filter}
        onChange={(e) => {
          setFilter(e.target.value as Filter);
          setPage(0);
        }}
        options={[
          { value: 'ALL', label: 'All' },
          { value: 'THREAD', label: 'Threads' },
          { value: 'REPLY', label: 'Replies' },
          { value: 'MEMBER', label: 'Members' },
        ]}
        style={{ marginBottom: 16 }}
      />
      {error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<ModerationQueueItem>
        rowKey={(item) => `${item.kind}:${item.targetType}:${item.targetId}`}
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'Nothing waiting for review.' }}
        pagination={{
          current: page + 1,
          pageSize: QUEUE_PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPage(next - 1),
        }}
      />
      {selected && (
        <QueueItemDrawer
          key={`${selected.targetType}:${selected.targetId}`}
          targetType={selected.targetType}
          targetId={selected.targetId}
          onClose={close}
          onDecided={(result) => {
            setNotice(
              `Decision saved: ${result.closedReports} ${result.closedReports === 1 ? 'report' : 'reports'} closed.`,
            );
            close();
          }}
          onPendingDecided={(decision) => {
            setNotice(PENDING_DECIDED[decision]);
            close();
          }}
        />
      )}
    </>
  );
}

/**
 * FRM-12: `/admin/moderation`, the Moderation queue: reported targets and, FRM-14, posts waiting for approval (with
 * Approve and Reject) oldest first, filtered by type; an item opens in a drawer (also from a notification's
 * `?target=<type>:<id>`). ADM-04 turns the page into tabs.
 */
export function ModerationQueuePage() {
  usePageTitle('Moderation');
  return (
    <>
      <Typography.Title level={2}>Moderation</Typography.Title>
      <Can
        perm="MODERATION_QUEUE"
        fallback={<Alert type="warning" showIcon title="You may not open the moderation queue." />}
      >
        <QueueContent />
      </Can>
    </>
  );
}
