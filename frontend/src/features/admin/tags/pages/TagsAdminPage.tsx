import { Alert, Button, Space, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useForumTags } from '../../../forum/api';
import { ConfirmActionDialog } from '../../users/components/ConfirmActionDialog';
import { useDeleteTag } from '../api';
import { TagDialog } from '../components/TagDialog';
import type { AdminTag } from '../types';

/** The open dialog: none, a new Tag, or the Tag being renamed. */
type Editing = { tag: AdminTag | null } | null;

function TagsContent() {
  const { data, isFetching, isError, error } = useForumTags();
  const remove = useDeleteTag();
  const [editing, setEditing] = useState<Editing>(null);
  const [deleting, setDeleting] = useState<AdminTag | null>(null);

  function closeDelete() {
    remove.reset();
    setDeleting(null);
  }

  const columns: ColumnsType<AdminTag> = [
    { title: 'Name', dataIndex: 'name' },
    { title: 'Slug', dataIndex: 'slug' },
    { title: 'Threads', dataIndex: 'threadCount' },
    {
      title: 'Actions',
      key: 'actions',
      render: (_: unknown, row) => (
        <Space>
          <Button size="small" aria-label={`Rename ${row.name}`} onClick={() => setEditing({ tag: row })}>
            Rename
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
      <Button type="primary" style={{ marginBottom: 16 }} onClick={() => setEditing({ tag: null })}>
        New tag
      </Button>
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<AdminTag>
        rowKey="id"
        columns={columns}
        dataSource={data ?? []}
        loading={isFetching}
        pagination={false}
        locale={{ emptyText: 'No tags yet.' }}
      />
      {editing && <TagDialog key={editing.tag?.id ?? 'new'} tag={editing.tag} onClose={() => setEditing(null)} />}
      <ConfirmActionDialog
        title="Delete tag"
        okText="Delete"
        danger
        open={deleting !== null}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => deleting && remove.mutate(deleting.id, { onSuccess: closeDelete })}
        onCancel={closeDelete}
      >
        <Typography.Paragraph>
          Delete the tag “{deleting?.name}”? It is removed from its {deleting?.threadCount ?? 0} visible thread(s); the
          threads stay.
        </Typography.Paragraph>
      </ConfirmActionDialog>
    </>
  );
}

/** FRM-02: `/admin/forum/tags`, the moderators' Tag list with add, rename and delete. */
export function TagsAdminPage() {
  usePageTitle('Forum tags');
  return (
    <>
      <Typography.Title level={2}>Forum tags</Typography.Title>
      <Can perm="FORUM_MODERATE" fallback={<Alert type="warning" showIcon title="You may not manage forum tags." />}>
        <TagsContent />
      </Can>
    </>
  );
}
