import { Alert, Button, Form, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { STATUS_LABELS, type PostStatus } from '../../posts/types';
import { ConfirmActionDialog } from '../../users/components/ConfirmActionDialog';
import { useDeleteSeries, useEditSeries, usePlaceLesson, useRemoveLesson, useSeriesDetail } from '../api';
import { AddLessonDialog } from '../components/AddLessonDialog';
import { MoveLessonDialog } from '../components/MoveLessonDialog';
import { SeriesFields } from '../components/SeriesFields';
import { seriesSchema, toEditRequest, toFormValues, type SeriesFormData, type SeriesFormValues } from '../schemas';
import type { SeriesDetail, SeriesLesson } from '../types';

function SeriesForm({ series }: { series: SeriesDetail }) {
  const edit = useEditSeries(series.id);
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<SeriesFormValues, unknown, SeriesFormData>({
    resolver: zodResolver(seriesSchema),
    defaultValues: toFormValues(series),
  });

  function submit(values: SeriesFormData) {
    edit.mutate(toEditRequest(values));
  }

  return (
    <Form
      layout="vertical"
      noValidate
      onSubmitCapture={(e) => void handleSubmit(submit)(e)}
      style={{ maxWidth: 640 }}
      aria-label="Series details"
    >
      {edit.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={edit.error instanceof ApiError ? edit.error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      {edit.isSuccess && <Alert type="success" showIcon title="Saved." style={{ marginBottom: 16 }} />}
      <SeriesFields control={control} errors={errors} slugEditable={false} />
      <Button type="primary" htmlType="submit" loading={edit.isPending}>
        Save
      </Button>
    </Form>
  );
}

function Lessons({ series }: { series: SeriesDetail }) {
  const place = usePlaceLesson();
  const remove = useRemoveLesson(series.id);
  const [adding, setAdding] = useState(false);
  const [moving, setMoving] = useState<SeriesLesson | null>(null);
  const [removing, setRemoving] = useState<SeriesLesson | null>(null);
  const count = series.lessons.length;

  function moveTo(lesson: SeriesLesson, position: number) {
    place.mutate({ seriesId: series.id, postId: lesson.postId, position });
  }

  function closeRemove() {
    remove.reset();
    setRemoving(null);
  }

  const columns: ColumnsType<SeriesLesson> = [
    { title: 'Lesson', dataIndex: 'position', width: 80 },
    {
      title: 'Post',
      dataIndex: 'title',
      render: (title: string, row) => <Link to={`/admin/posts/${row.postId}`}>{title}</Link>,
    },
    { title: 'Status', dataIndex: 'status', render: (status: PostStatus) => <Tag>{STATUS_LABELS[status]}</Tag> },
    {
      title: 'Actions',
      key: 'actions',
      render: (_: unknown, row) => (
        <Space wrap>
          <Button
            size="small"
            aria-label={`Move up ${row.title}`}
            disabled={row.position === 1 || place.isPending}
            onClick={() => moveTo(row, row.position - 1)}
          >
            Move up
          </Button>
          <Button
            size="small"
            aria-label={`Move down ${row.title}`}
            disabled={row.position === count || place.isPending}
            onClick={() => moveTo(row, row.position + 1)}
          >
            Move down
          </Button>
          <Button size="small" aria-label={`Move ${row.title} to another series`} onClick={() => setMoving(row)}>
            Move to series…
          </Button>
          <Button size="small" danger aria-label={`Remove ${row.title}`} onClick={() => setRemoving(row)}>
            Remove
          </Button>
        </Space>
      ),
    },
  ];

  return (
    <section aria-labelledby="series-lessons">
      <Space style={{ display: 'flex', justifyContent: 'space-between', margin: '32px 0 16px' }}>
        <Typography.Title level={3} id="series-lessons" style={{ margin: 0 }}>
          Lessons
        </Typography.Title>
        <Button onClick={() => setAdding(true)}>Add post</Button>
      </Space>
      <Typography.Paragraph type="secondary">
        Readers see only published lessons, numbered among themselves; drafts wait here in their place.
      </Typography.Paragraph>
      {place.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={place.error instanceof ApiError ? place.error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<SeriesLesson>
        rowKey="postId"
        columns={columns}
        dataSource={series.lessons}
        pagination={false}
        locale={{ emptyText: 'No lessons yet. Add a post to start.' }}
      />
      {adding && <AddLessonDialog series={series} onClose={() => setAdding(false)} />}
      {moving && <MoveLessonDialog fromSeriesId={series.id} lesson={moving} onClose={() => setMoving(null)} />}
      <ConfirmActionDialog
        title="Remove lesson"
        okText="Remove"
        danger
        open={removing !== null}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => removing && remove.mutate(removing.postId, { onSuccess: closeRemove })}
        onCancel={closeRemove}
      >
        <Typography.Paragraph>
          Remove “{removing?.title}” from this series? The post itself stays as it is.
        </Typography.Paragraph>
      </ConfirmActionDialog>
    </section>
  );
}

function SeriesEditorContent({ id }: { id: string }) {
  const navigate = useNavigate();
  const series = useSeriesDetail(id);
  const remove = useDeleteSeries();
  const [deleting, setDeleting] = useState(false);
  usePageTitle(series.data ? `Series: ${series.data.title}` : 'Series');

  if (series.isPending) return <PageSpinner />;
  if (series.isError) {
    const notFound = series.error instanceof ApiError && series.error.status === 404;
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={
          notFound
            ? 'This series does not exist.'
            : series.error instanceof ApiError
              ? series.error.message
              : errorMessage(undefined)
        }
      />
    );
  }
  const data = series.data;

  function closeDelete() {
    remove.reset();
    setDeleting(false);
  }

  return (
    <>
      <Typography.Paragraph type="secondary">
        Address: <Link to={`/series/${data.slug}/`}>/series/{data.slug}/</Link>
      </Typography.Paragraph>
      <SeriesForm key={data.id} series={data} />
      <Lessons series={data} />
      <Button danger style={{ marginTop: 32 }} onClick={() => setDeleting(true)}>
        Delete series
      </Button>
      <ConfirmActionDialog
        title="Delete series"
        okText="Delete"
        danger
        open={deleting}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => remove.mutate(data.id, { onSuccess: () => navigate('/admin/series') })}
        onCancel={closeDelete}
      >
        <Typography.Paragraph>
          Delete the series “{data.title}”? Its address /series/{data.slug}/ stops working. A series with lessons cannot
          be deleted.
        </Typography.Paragraph>
      </ConfirmActionDialog>
    </>
  );
}

/** CMS-04: `/admin/series/:id`, a Series' details and its Lessons (move up and down, move, remove, add a post). */
export function SeriesEditorPage() {
  const { id = '' } = useParams();
  return (
    <>
      <Typography.Title level={2}>
        <Link to="/admin/series">Series</Link>
      </Typography.Title>
      <Can perm="POST_WRITE" fallback={<Alert type="warning" showIcon title="You may not manage series." />}>
        <SeriesEditorContent id={id} />
      </Can>
    </>
  );
}
