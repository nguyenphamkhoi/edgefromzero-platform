import { Alert, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { useMyProfile } from '../../../profile/api';
import { KIND_LABELS, SITE_AUTHOR, type PostKind } from '../../posts/types';
import { useReviewQueue } from '../api';
import type { ReviewQueueItem } from '../types';

const PAGE_SIZE = 25;

function columns(timeZone: string | undefined): ColumnsType<ReviewQueueItem> {
  return [
    {
      title: 'Title',
      dataIndex: 'title',
      render: (title: string, row) => (
        <>
          <Link to={`/admin/review/${row.id}`}>{title}</Link>
          {row.republication && (
            <Tag color="blue" style={{ marginLeft: 8 }}>
              Republication
            </Tag>
          )}
        </>
      ),
    },
    {
      title: 'Author',
      dataIndex: 'author',
      render: (author: ReviewQueueItem['author']) => author?.displayName ?? SITE_AUTHOR,
    },
    { title: 'Kind', dataIndex: 'kind', render: (kind: PostKind) => KIND_LABELS[kind] },
    {
      title: 'Submitted',
      dataIndex: 'submittedAt',
      render: (value: string) => formatInZone(value, timeZone),
    },
  ];
}

function ReviewQueueContent() {
  const [page, setPage] = useState(0);
  const { data, isFetching, isError, error } = useReviewQueue({ page, size: PAGE_SIZE });
  const profile = useMyProfile();

  return (
    <>
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<ReviewQueueItem>
        rowKey="id"
        columns={columns(profile.data?.timeZone)}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'No posts are waiting for review.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPage(next - 1),
        }}
      />
    </>
  );
}

/** ADM-07: `/admin/review`, the posts in review, oldest submission first. */
export function ReviewQueuePage() {
  usePageTitle('Review');
  return (
    <>
      <Typography.Title level={2}>Review</Typography.Title>
      <Can perm="POST_PUBLISH" fallback={<Alert type="warning" showIcon title="You may not review posts." />}>
        <ReviewQueueContent />
      </Can>
    </>
  );
}
