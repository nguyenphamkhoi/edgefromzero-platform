import { Alert, Button, Input, Space, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { ConfirmActionDialog } from '../../users/components/ConfirmActionDialog';
import { useDeleteRedirect, useRedirects } from '../api';
import { RedirectDialog } from '../components/RedirectDialog';
import type { Redirect } from '../types';

const PAGE_SIZE = 25;

/** The open dialog: none, a new Redirect, or the Redirect whose target changes. */
type Editing = { redirect: Redirect | null } | null;

/** The viewer's own time zone. */
function formatTime(iso: string | null | undefined): string {
  return iso ? new Date(iso).toLocaleString() : 'Never';
}

function RedirectsContent() {
  const [q, setQ] = useState<string | undefined>(undefined);
  const [page, setPage] = useState(0);
  const { data, isFetching, isError, error } = useRedirects({ q, page, size: PAGE_SIZE });
  const remove = useDeleteRedirect();
  const [editing, setEditing] = useState<Editing>(null);
  const [deleting, setDeleting] = useState<Redirect | null>(null);

  function closeDelete() {
    remove.reset();
    setDeleting(null);
  }

  const columns: ColumnsType<Redirect> = [
    {
      title: 'Old address',
      dataIndex: 'fromPath',
      render: (path: string) => <Typography.Text code>{path}</Typography.Text>,
    },
    {
      title: 'Redirects to',
      dataIndex: 'toPath',
      render: (path: string) => <Typography.Text code>{path}</Typography.Text>,
    },
    { title: 'Status', dataIndex: 'statusCode' },
    { title: 'Hits', dataIndex: 'hits' },
    { title: 'Last hit', dataIndex: 'lastHitAt', render: (at: string | null) => formatTime(at) },
    { title: 'Created', dataIndex: 'createdAt', render: (at: string) => formatTime(at) },
    {
      title: 'Actions',
      key: 'actions',
      render: (_: unknown, row) => (
        <Space>
          <Button
            size="small"
            aria-label={`Change target of ${row.fromPath}`}
            onClick={() => setEditing({ redirect: row })}
          >
            Change target
          </Button>
          <Button size="small" danger aria-label={`Delete ${row.fromPath}`} onClick={() => setDeleting(row)}>
            Delete
          </Button>
        </Space>
      ),
    },
  ];

  return (
    <>
      <Space wrap style={{ marginBottom: 16 }}>
        <Input.Search
          aria-label="Search redirects"
          placeholder="Part of either address"
          allowClear
          maxLength={100}
          onSearch={(value) => {
            const text = value.trim();
            setQ(text ? text : undefined);
            setPage(0);
          }}
          style={{ width: 320 }}
        />
        <Button type="primary" onClick={() => setEditing({ redirect: null })}>
          New redirect
        </Button>
      </Space>
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<Redirect>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: q ? 'No redirect matches.' : 'No redirects yet.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPage(next - 1),
        }}
      />
      {editing && (
        <RedirectDialog
          key={editing.redirect?.id ?? 'new'}
          redirect={editing.redirect}
          onClose={() => setEditing(null)}
        />
      )}
      <ConfirmActionDialog
        title="Delete redirect"
        okText="Delete"
        danger
        open={deleting !== null}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => deleting && remove.mutate(deleting.id, { onSuccess: closeDelete })}
        onCancel={closeDelete}
      >
        <Typography.Paragraph>
          Delete the redirect from {deleting?.fromPath} to {deleting?.toPath}? Links to the old address stop working.
        </Typography.Paragraph>
      </ConfirmActionDialog>
    </>
  );
}

/** CMS-06: `/admin/redirects`, the Redirect table with search, hits, and dialogs to add, retarget and delete. */
export function RedirectsPage() {
  usePageTitle('Redirects');
  return (
    <>
      <Typography.Title level={2}>Redirects</Typography.Title>
      <Can perm="REDIRECT_MANAGE" fallback={<Alert type="warning" showIcon title="You may not manage redirects." />}>
        <RedirectsContent />
      </Can>
    </>
  );
}
