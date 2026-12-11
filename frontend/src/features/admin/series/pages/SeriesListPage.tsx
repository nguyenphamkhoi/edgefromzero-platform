import { Alert, Button, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useSeriesList } from '../api';
import { SeriesDialog } from '../components/SeriesDialog';
import { SERIES_STATUS_LABELS, type SeriesListItem, type SeriesStatus } from '../types';

const PAGE_SIZE = 25;

const columns: ColumnsType<SeriesListItem> = [
  {
    title: 'Title',
    dataIndex: 'title',
    render: (title: string, row) => <Link to={`/admin/series/${row.id}`}>{title}</Link>,
  },
  { title: 'Slug', dataIndex: 'slug' },
  {
    title: 'Status',
    dataIndex: 'status',
    render: (status: SeriesStatus) => <Tag>{SERIES_STATUS_LABELS[status]}</Tag>,
  },
  { title: 'Lessons', dataIndex: 'lessonCount' },
];

function SeriesListContent() {
  const navigate = useNavigate();
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const { data, isFetching, isError, error } = useSeriesList(page, PAGE_SIZE);

  return (
    <>
      <Button type="primary" style={{ marginBottom: 16 }} onClick={() => setCreating(true)}>
        New series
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
      <Table<SeriesListItem>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'No series yet.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPage(next - 1),
        }}
      />
      {creating && (
        <SeriesDialog
          onCreated={(series) => navigate(`/admin/series/${series.id}`)}
          onClose={() => setCreating(false)}
        />
      )}
    </>
  );
}

/** CMS-04: `/admin/series`, the Authors' Series list with create. */
export function SeriesListPage() {
  usePageTitle('Series');
  return (
    <>
      <Typography.Title level={2}>Series</Typography.Title>
      <Can perm="POST_WRITE" fallback={<Alert type="warning" showIcon title="You may not manage series." />}>
        <SeriesListContent />
      </Can>
    </>
  );
}
