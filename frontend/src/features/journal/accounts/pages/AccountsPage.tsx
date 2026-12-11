import { Alert, Button, Segmented, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { ImportDialog } from '../../imports/components/ImportDialog';
import { useDeleteTradingAccount, useTradingAccounts, useUpdateTradingAccount } from '../api';
import { AccountDialog } from '../components/AccountDialog';
import { toUpdateRequest } from '../schemas';
import { formatOffset, KIND_LABELS, PLATFORM_LABELS, type ArchivedFilter, type TradingAccount } from '../types';

const PAGE_SIZE = 50;

const FILTERS: { value: ArchivedFilter; label: string }[] = [
  { value: 'false', label: 'Active' },
  { value: 'true', label: 'Archived' },
  { value: 'all', label: 'All' },
];

/** The open dialog: none, a new account, or the account being edited. */
type Editing = { account: TradingAccount | null } | null;

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

/**
 * JRN-01: `/journal/accounts`, the member's Trading accounts with create, edit, archive and delete. An account with
 * Trades cannot be deleted; archiving hides it from the pickers and keeps it here under Archived and All.
 */
export function AccountsPage() {
  usePageTitle('Trading accounts');
  const [archived, setArchived] = useState<ArchivedFilter>('false');
  const [page, setPage] = useState(0);
  const { data, isFetching, isError, error } = useTradingAccounts(archived, page, PAGE_SIZE);
  const archive = useUpdateTradingAccount();
  const remove = useDeleteTradingAccount();
  const [editing, setEditing] = useState<Editing>(null);
  const [deleting, setDeleting] = useState<TradingAccount | null>(null);
  const [importing, setImporting] = useState<TradingAccount | null>(null);

  function closeDelete() {
    remove.reset();
    setDeleting(null);
  }

  const columns: ColumnsType<TradingAccount> = [
    {
      title: 'Name',
      dataIndex: 'name',
      render: (name: string, row) => (
        <Space>
          {name}
          {row.archived && <Tag>Archived</Tag>}
        </Space>
      ),
    },
    { title: 'Broker', dataIndex: 'broker', render: (broker: string | null | undefined) => broker ?? '—' },
    { title: 'Platform', dataIndex: 'platform', render: (value: TradingAccount['platform']) => PLATFORM_LABELS[value] },
    { title: 'Kind', dataIndex: 'kind', render: (value: TradingAccount['kind']) => KIND_LABELS[value] },
    {
      title: 'Starting balance',
      dataIndex: 'startingBalance',
      render: (balance: string, row) => `${balance} ${row.currency}`,
    },
    { title: 'Server time', dataIndex: 'serverUtcOffsetMinutes', render: (minutes: number) => formatOffset(minutes) },
    {
      title: 'Actions',
      key: 'actions',
      render: (_: unknown, row) => (
        <Space>
          <Button size="small" aria-label={`Edit ${row.name}`} onClick={() => setEditing({ account: row })}>
            Edit
          </Button>
          {!row.archived && (
            <Button size="small" aria-label={`Import report into ${row.name}`} onClick={() => setImporting(row)}>
              Import report
            </Button>
          )}
          <Button
            size="small"
            aria-label={`${row.archived ? 'Restore' : 'Archive'} ${row.name}`}
            loading={archive.isPending && archive.variables?.id === row.id}
            onClick={() => archive.mutate({ id: row.id, request: toUpdateRequest(row, !row.archived) })}
          >
            {row.archived ? 'Restore' : 'Archive'}
          </Button>
          <Button size="small" danger aria-label={`Delete ${row.name}`} onClick={() => setDeleting(row)}>
            Delete
          </Button>
        </Space>
      ),
    },
  ];

  return (
    <>
      <Typography.Title level={2}>Trading accounts</Typography.Title>
      <Space style={{ marginBottom: 16 }} wrap>
        <Button type="primary" onClick={() => setEditing({ account: null })}>
          New account
        </Button>
        <Segmented<ArchivedFilter>
          aria-label="Show accounts"
          options={FILTERS}
          value={archived}
          onChange={(value) => {
            setArchived(value);
            setPage(0);
          }}
        />
      </Space>
      {(isError || archive.isError) && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={problem(isError ? error : archive.error)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<TradingAccount>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: archived === 'false' ? 'No accounts yet. Add your first account.' : 'No accounts here.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          hideOnSinglePage: true,
          onChange: (next) => setPage(next - 1),
        }}
      />
      {editing && (
        <AccountDialog key={editing.account?.id ?? 'new'} account={editing.account} onClose={() => setEditing(null)} />
      )}
      {importing && <ImportDialog key={importing.id} account={importing} onClose={() => setImporting(null)} />}
      <ConfirmDialog
        title="Delete account"
        okText="Delete"
        open={deleting !== null}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => deleting && remove.mutate(deleting.id, { onSuccess: closeDelete })}
        onCancel={closeDelete}
      >
        <Typography.Paragraph>
          Delete the account “{deleting?.name}”? An account with trades cannot be deleted; archive it instead.
        </Typography.Paragraph>
      </ConfirmDialog>
    </>
  );
}
