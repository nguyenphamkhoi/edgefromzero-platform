import { Alert, Button, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { ConfirmActionDialog } from '../../users/components/ConfirmActionDialog';
import { useAdminCategories, useDeleteCategory } from '../api';
import { CategoryDialog } from '../components/CategoryDialog';
import { WHO_CAN_START_LABELS, type AdminCategory, type WhoCanStart } from '../types';

/** The open dialog: none, a new Category, or the Category being edited. */
type Editing = { category: AdminCategory | null } | null;

function CategoriesContent() {
  const { data, isFetching, isError, error } = useAdminCategories();
  const remove = useDeleteCategory();
  const [editing, setEditing] = useState<Editing>(null);
  const [deleting, setDeleting] = useState<AdminCategory | null>(null);

  function closeDelete() {
    remove.reset();
    setDeleting(null);
  }

  const columns: ColumnsType<AdminCategory> = [
    {
      title: 'Name',
      dataIndex: 'name',
      render: (name: string, row) => (
        <Space>
          <span
            aria-hidden
            style={{ display: 'inline-block', width: 12, height: 12, borderRadius: 2, background: row.colour }}
          />
          {name}
          {row.system && <Tag>System</Tag>}
        </Space>
      ),
    },
    { title: 'Slug', dataIndex: 'slug' },
    { title: 'Position', dataIndex: 'position' },
    {
      title: 'Who may start threads',
      dataIndex: 'whoCanStart',
      render: (value: WhoCanStart) => WHO_CAN_START_LABELS[value],
    },
    { title: 'Q&A', dataIndex: 'qaMode', render: (qaMode: boolean) => (qaMode ? 'Yes' : 'No') },
    { title: 'Threads', dataIndex: 'threadCount' },
    {
      title: 'Actions',
      key: 'actions',
      render: (_: unknown, row) => (
        <Space>
          <Button size="small" aria-label={`Edit ${row.name}`} onClick={() => setEditing({ category: row })}>
            Edit
          </Button>
          {!row.system && (
            <Button size="small" danger aria-label={`Delete ${row.name}`} onClick={() => setDeleting(row)}>
              Delete
            </Button>
          )}
        </Space>
      ),
    },
  ];

  return (
    <>
      <Button type="primary" style={{ marginBottom: 16 }} onClick={() => setEditing({ category: null })}>
        New category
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
      <Table<AdminCategory>
        rowKey="id"
        columns={columns}
        dataSource={data ?? []}
        loading={isFetching}
        pagination={false}
        locale={{ emptyText: 'No categories yet.' }}
      />
      {editing && (
        <CategoryDialog
          key={editing.category?.id ?? 'new'}
          category={editing.category}
          onClose={() => setEditing(null)}
        />
      )}
      <ConfirmActionDialog
        title="Delete category"
        okText="Delete"
        danger
        open={deleting !== null}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => deleting && remove.mutate(deleting.id, { onSuccess: closeDelete })}
        onCancel={closeDelete}
      >
        <Typography.Paragraph>
          Delete the category “{deleting?.name}”? Its address /forum/c/{deleting?.slug} stops working.
        </Typography.Paragraph>
      </ConfirmActionDialog>
    </>
  );
}

/** FRM-01: `/admin/forum/categories`, the Administrators' Category list with create, edit and delete. */
export function CategoriesAdminPage() {
  usePageTitle('Forum categories');
  return (
    <>
      <Typography.Title level={2}>Forum categories</Typography.Title>
      <Can
        perm="CATEGORY_MANAGE"
        fallback={<Alert type="warning" showIcon title="You may not manage forum categories." />}
      >
        <CategoriesContent />
      </Can>
    </>
  );
}
