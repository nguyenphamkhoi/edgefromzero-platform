import { Alert, Button, Input, Modal, Table, Tag } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { hasPerm, useAuthStore } from '../../../../shared/auth/authStore';
import { useStaffPosts } from '../../posts/api';
import { STATUS_LABELS, type PostListItem, type PostStatus } from '../../posts/types';
import { usePlaceLesson } from '../api';
import type { SeriesDetail } from '../types';

const PAGE_SIZE = 10;

interface AddLessonDialogProps {
  series: SeriesDetail;
  onClose: () => void;
}

/**
 * CMS-04: find a post by title (`searchStaffPosts`; every post with `POST_PUBLISH`, else the Author's own) and add it
 * as the last Lesson. A post of another Series moves here.
 */
export function AddLessonDialog({ series, onClose }: AddLessonDialogProps) {
  const seesAll = useAuthStore((s) => hasPerm(s.user, 'POST_PUBLISH'));
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const posts = useStaffPosts({ scope: seesAll ? 'all' : 'mine', q: q === '' ? undefined : q, page, size: PAGE_SIZE });
  const place = usePlaceLesson();
  const inSeries = new Set(series.lessons.map((lesson) => lesson.postId));

  const columns: ColumnsType<PostListItem> = [
    { title: 'Title', dataIndex: 'title' },
    { title: 'Status', dataIndex: 'status', render: (status: PostStatus) => <Tag>{STATUS_LABELS[status]}</Tag> },
    {
      title: 'Action',
      key: 'action',
      render: (_: unknown, row) =>
        inSeries.has(row.id) ? (
          'In this series'
        ) : (
          <Button
            size="small"
            aria-label={`Add ${row.title}`}
            loading={place.isPending && place.variables?.postId === row.id}
            onClick={() => place.mutate({ seriesId: series.id, postId: row.id, position: series.lessons.length + 1 })}
          >
            Add
          </Button>
        ),
    },
  ];

  return (
    <Modal title="Add post" open footer={null} onCancel={onClose} destroyOnHidden>
      <Input.Search
        aria-label="Search posts by title"
        placeholder="Title contains…"
        allowClear
        onSearch={(value) => {
          setQ(value.trim());
          setPage(0);
        }}
        style={{ marginBottom: 16 }}
      />
      {(posts.isError || place.isError) && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={
            (posts.error ?? place.error) instanceof ApiError
              ? (posts.error ?? place.error)?.message
              : errorMessage(undefined)
          }
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<PostListItem>
        rowKey="id"
        size="small"
        columns={columns}
        dataSource={posts.data?.items ?? []}
        loading={posts.isFetching}
        locale={{ emptyText: 'No posts match.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: posts.data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPage(next - 1),
        }}
      />
    </Modal>
  );
}
