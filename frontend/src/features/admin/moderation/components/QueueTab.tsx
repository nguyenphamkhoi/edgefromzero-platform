import { Alert, Button, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { hasPerm, useAuthStore } from '../../../../shared/auth/authStore';
import { useModerationQueue } from '../api';
import { QUEUE_KEYS, readQueueFilters, withParams, type QueueFilters } from '../filters';
import {
  MAX_BULK_DISMISS,
  parseTarget,
  PENDING_DECIDED,
  QUEUE_PAGE_SIZE,
  REASON_LABELS,
  TARGET_TYPE_LABELS,
  targetKey,
  type BulkDismissal,
  type ModerationQueueItem,
} from '../types';
import { BulkDismissDialog, BulkDismissSummary, type SelectedTarget } from './BulkDismissDialog';
import { PendingDecisionButtons } from './PendingDecisionButtons';
import { QueueFilterBar } from './QueueFilterBar';
import { QueueItemDrawer } from './QueueItemDrawer';

function rowKey(item: ModerationQueueItem): string {
  return `${item.kind}:${targetKey(item)}`;
}

/** Only reported items can be dismissed; a post waiting for approval has no Reports. */
function selectable(item: ModerationQueueItem): boolean {
  return item.kind === 'REPORT';
}

/**
 * FRM-12's queue (reported targets and, FRM-14, posts waiting for approval, with Approve and Reject; an item opens in a
 * drawer, also from a notification's `?target=<type>:<id>`), with ADM-04's filters, sort and bulk dismissal: rows are
 * selected across pages, at most 50, and "Dismiss selected" confirms the count and lists the skipped afterwards.
 */
export function QueueTab() {
  const [params, setParams] = useSearchParams();
  const filters = readQueueFilters(params);
  const filterKey = JSON.stringify(filters);
  // The page belongs to one set of filters: a filter change starts again at the first page.
  const [paging, setPaging] = useState({ filterKey, page: 0 });
  const page = paging.filterKey === filterKey ? paging.page : 0;
  const [selected, setSelected] = useState<Map<string, SelectedTarget>>(new Map());
  const [confirming, setConfirming] = useState(false);
  const [summary, setSummary] = useState<{ result: BulkDismissal; snippets: Map<string, string> } | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const canModerate = useAuthStore((s) => hasPerm(s.user, 'FORUM_MODERATE'));
  const { data, isFetching, error } = useModerationQueue({ ...filters, page, size: QUEUE_PAGE_SIZE });
  const items = data?.items ?? [];
  const opened = parseTarget(params.get('target'));

  const changeFilters = (next: QueueFilters) => {
    setParams(withParams(params, Object.fromEntries(QUEUE_KEYS.map((key) => [key, next[key]]))));
    setSelected(new Map());
  };
  const open = (item: ModerationQueueItem) => {
    setNotice(null);
    setParams(withParams(params, { target: targetKey(item) }));
  };
  const close = () => setParams(withParams(params, { target: null }));

  const selectPage = () => {
    const next = new Map(selected);
    for (const item of items) {
      if (next.size >= MAX_BULK_DISMISS) break;
      if (selectable(item)) {
        next.set(rowKey(item), { targetType: item.targetType, targetId: item.targetId, snippet: item.snippet });
      }
    }
    setSelected(next);
  };
  const dismissed = (result: BulkDismissal) => {
    const snippets = new Map([...selected.values()].map((target) => [targetKey(target), target.snippet]));
    setSummary({ result, snippets });
    setSelected(new Map());
    setConfirming(false);
  };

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
      {summary && (
        <BulkDismissSummary result={summary.result} snippets={summary.snippets} onClose={() => setSummary(null)} />
      )}
      <QueueFilterBar filters={filters} onChange={changeFilters} />
      {canModerate && (
        <Space wrap style={{ marginBottom: 16 }}>
          <Button onClick={selectPage} disabled={!items.some(selectable) || selected.size >= MAX_BULK_DISMISS}>
            Select page
          </Button>
          <Button onClick={() => setSelected(new Map())} disabled={selected.size === 0}>
            Clear selection
          </Button>
          <Button type="primary" disabled={selected.size === 0} onClick={() => setConfirming(true)}>
            Dismiss selected
          </Button>
          <Typography.Text type="secondary" aria-live="polite">
            {selected.size} of at most {MAX_BULK_DISMISS} selected
          </Typography.Text>
        </Space>
      )}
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
        caption="Moderation queue"
        rowKey={rowKey}
        columns={columns}
        dataSource={items}
        loading={isFetching}
        locale={{ emptyText: 'Nothing waiting for review.' }}
        rowSelection={
          canModerate
            ? {
                hideSelectAll: true,
                preserveSelectedRowKeys: true,
                selectedRowKeys: [...selected.keys()],
                getCheckboxProps: (item) => ({
                  disabled: !selectable(item) || (!selected.has(rowKey(item)) && selected.size >= MAX_BULK_DISMISS),
                  'aria-label': `Select ${item.snippet}`,
                }),
                onChange: (keys, rows) => {
                  const next = new Map<string, SelectedTarget>();
                  for (const key of keys) {
                    const known = selected.get(String(key));
                    const row = rows.find((candidate) => candidate && rowKey(candidate) === key);
                    if (known) next.set(String(key), known);
                    else if (row && next.size < MAX_BULK_DISMISS) {
                      next.set(String(key), {
                        targetType: row.targetType,
                        targetId: row.targetId,
                        snippet: row.snippet,
                      });
                    }
                  }
                  setSelected(next);
                },
              }
            : undefined
        }
        pagination={{
          current: page + 1,
          pageSize: QUEUE_PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPaging({ filterKey, page: next - 1 }),
        }}
      />
      {canModerate && (
        <BulkDismissDialog
          open={confirming}
          targets={[...selected.values()]}
          onCancel={() => setConfirming(false)}
          onDone={dismissed}
        />
      )}
      {opened && (
        <QueueItemDrawer
          key={targetKey(opened)}
          targetType={opened.targetType}
          targetId={opened.targetId}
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
