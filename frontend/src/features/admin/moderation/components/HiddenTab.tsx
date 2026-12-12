import { Alert, Button, Input, Select, Space, Table, Tag } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useId, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { useHiddenContent, useRestoreHidden } from '../api';
import { HIDDEN_KEYS, readHiddenFilters, withParams } from '../filters';
import { HIDDEN_PAGE_SIZE, MAX_SEARCH_LENGTH, TARGET_TYPE_LABELS, targetKey, type HiddenContentItem } from '../types';

/** Where a hidden thread or reply is read (a holder of `FORUM_MODERATE` sees hidden content on the thread page). */
function contentPath(item: HiddenContentItem): string {
  const thread = `/forum/t/${item.number}`;
  return item.replyNumber != null ? `${thread}#reply-${item.replyNumber}` : thread;
}

function RestoreButton({ item, onRestored }: { item: HiddenContentItem; onRestored: () => void }) {
  const restore = useRestoreHidden();
  return (
    <Space orientation="vertical" size="small">
      {restore.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={restore.error instanceof ApiError ? restore.error.message : errorMessage(undefined)}
        />
      )}
      <Button
        size="small"
        loading={restore.isPending}
        onClick={() => {
          // The row leaves the list once the list refetches, so the notice is set from the promise, not the observer.
          void restore.mutateAsync(item).then(onRestored, () => undefined);
        }}
        aria-label={`Restore ${item.snippet}`}
      >
        Restore
      </Button>
    </Space>
  );
}

/**
 * ADM-04: hidden threads and replies, newest hidden first, filtered by type and a text search; "Restore" (FRM-08's
 * restore) shows the content to everyone again and the row leaves the list.
 */
export function HiddenTab() {
  const id = useId();
  const [params, setParams] = useSearchParams();
  const filters = readHiddenFilters(params);
  const filterKey = JSON.stringify(filters);
  const [paging, setPaging] = useState({ filterKey, page: 0 });
  const page = paging.filterKey === filterKey ? paging.page : 0;
  const [notice, setNotice] = useState<string | null>(null);
  const { data, isFetching, error } = useHiddenContent({ ...filters, page, size: HIDDEN_PAGE_SIZE });

  const columns: ColumnsType<HiddenContentItem> = [
    {
      title: 'Content',
      render: (_, item) => (
        <Space>
          <Tag>{TARGET_TYPE_LABELS[item.targetType]}</Tag>
          <Link to={contentPath(item)}>{item.snippet}</Link>
        </Space>
      ),
    },
    { title: 'Author', render: (_, item) => (item.authorHandle ? `@${item.authorHandle}` : '—') },
    { title: 'Open reports', dataIndex: 'openReports' },
    { title: 'Hidden since', dataIndex: 'hiddenSince', render: (value: string) => new Date(value).toLocaleString() },
    {
      title: 'Actions',
      render: (_, item) => (
        <Can perm="FORUM_MODERATE">
          <RestoreButton
            item={item}
            onRestored={() => setNotice(`${TARGET_TYPE_LABELS[item.targetType]} restored: everyone can see it again.`)}
          />
        </Can>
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
      <Space wrap align="end" style={{ marginBottom: 16 }} role="group" aria-label="Hidden content filters">
        <Space orientation="vertical" size={4}>
          <label htmlFor={`${id}-type`}>Type</label>
          <Select<string>
            id={`${id}-type`}
            aria-label="Type"
            style={{ width: 150 }}
            value={filters.targetType ?? ''}
            onChange={(value) => setParams(withParams(params, { [HIDDEN_KEYS.targetType]: value }))}
            options={[
              { value: '', label: 'Threads and replies' },
              { value: 'THREAD', label: 'Threads' },
              { value: 'REPLY', label: 'Replies' },
            ]}
          />
        </Space>
        <Space orientation="vertical" size={4}>
          <label htmlFor={`${id}-q`}>Search hidden content</label>
          <Input.Search
            key={filters.q ?? ''}
            id={`${id}-q`}
            aria-label="Search hidden content"
            allowClear
            maxLength={MAX_SEARCH_LENGTH}
            defaultValue={filters.q ?? undefined}
            style={{ width: 260 }}
            onSearch={(value) => setParams(withParams(params, { [HIDDEN_KEYS.q]: value.trim() }))}
          />
        </Space>
      </Space>
      {error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<HiddenContentItem>
        caption="Hidden content"
        rowKey={targetKey}
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'Nothing is hidden.' }}
        pagination={{
          current: page + 1,
          pageSize: HIDDEN_PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPaging({ filterKey, page: next - 1 }),
        }}
      />
    </>
  );
}
