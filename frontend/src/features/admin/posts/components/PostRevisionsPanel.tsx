import { Alert, Button, Card, Modal, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { RichTextView } from '../../../../shared/richtext/RichTextView';
import { usePostRevision, usePostRevisions, useRestorePostRevision } from '../api';
import {
  isLocked,
  REASON_LABELS,
  SITE_AUTHOR,
  type PostView,
  type RevisionListItem,
  type RevisionReason,
} from '../types';

const PAGE_SIZE = 10;

/** A time shown in the member's local time zone. */
function localTime(iso: string): string {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
}

function failure(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

interface ViewerProps {
  post: PostView;
  number: number | undefined;
  onClose: () => void;
  onRestored: () => void;
}

/** One Revision, its Review comment, and the restore with its confirmation. */
function RevisionViewer({ post, number, onClose, onRestored }: ViewerProps) {
  const revision = usePostRevision(post.id, number);
  const restore = useRestorePostRevision(post.id);
  const [confirming, setConfirming] = useState(false);
  const locked = isLocked(post.status);

  function close() {
    restore.reset();
    setConfirming(false);
    onClose();
  }

  function confirmRestore() {
    if (number === undefined) return;
    restore.mutate(
      { number, version: post.version },
      {
        onSuccess: () => {
          close();
          onRestored();
        },
      },
    );
  }

  const data = revision.data;
  return (
    <>
      <Modal
        title={number === undefined ? 'Revision' : `Revision ${number}`}
        open={number !== undefined}
        width={820}
        onCancel={close}
        destroyOnHidden
        footer={
          <Space>
            <Button onClick={close}>Close</Button>
            <Button
              type="primary"
              disabled={locked || !data}
              title={locked ? 'A post in review or scheduled cannot be changed.' : undefined}
              onClick={() => setConfirming(true)}
            >
              Restore
            </Button>
          </Space>
        }
      >
        {revision.isPending && <PageSpinner />}
        {revision.isError && <Alert type="error" role="alert" showIcon title={failure(revision.error)} />}
        {data && (
          <>
            <Typography.Paragraph type="secondary">
              {REASON_LABELS[data.reason]} · {data.createdBy?.displayName ?? SITE_AUTHOR} · {localTime(data.createdAt)}
            </Typography.Paragraph>
            {data.reviewComment && (
              <Alert
                type="warning"
                showIcon
                title="Review comment"
                description={<span style={{ whiteSpace: 'pre-wrap' }}>{data.reviewComment}</span>}
                style={{ marginBottom: 16 }}
              />
            )}
            <Typography.Title level={4}>{data.title}</Typography.Title>
            <Typography.Paragraph>{data.excerpt}</Typography.Paragraph>
            <RichTextView html={data.bodyHtml} />
          </>
        )}
      </Modal>
      <Modal
        title={`Restore revision ${number ?? ''}?`}
        open={confirming}
        okText="Restore"
        cancelText="Cancel"
        okButtonProps={{ loading: restore.isPending }}
        onOk={confirmRestore}
        onCancel={() => {
          restore.reset();
          setConfirming(false);
        }}
        destroyOnHidden
      >
        <Typography.Paragraph>
          Its title, excerpt and body replace the post&apos;s current ones as a new change; unsaved changes in the
          editor are lost.
          {post.status === 'PUBLISHED' && ' The post is published, so the change is live at once.'}
        </Typography.Paragraph>
        {restore.isError && (
          <Alert type="error" role="alert" showIcon title={failure(restore.error)} style={{ marginTop: 16 }} />
        )}
      </Modal>
    </>
  );
}

/**
 * CMS-03: the post's Revisions on the editor page, newest first; a Revision opens in a viewer that restores it as a new
 * change of the post (not while it is In review or Scheduled). `onRestored` reloads the editor's form.
 */
export function PostRevisionsPanel({ post, onRestored }: { post: PostView; onRestored: () => void }) {
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<number | undefined>(undefined);
  const { data, isFetching, isError, error } = usePostRevisions(post.id, { page, size: PAGE_SIZE });

  const columns: ColumnsType<RevisionListItem> = [
    { title: 'No.', dataIndex: 'number', width: 64 },
    { title: 'Reason', dataIndex: 'reason', render: (reason: RevisionReason) => <Tag>{REASON_LABELS[reason]}</Tag> },
    { title: 'Title', dataIndex: 'title' },
    {
      title: 'By',
      dataIndex: 'createdBy',
      render: (who: RevisionListItem['createdBy']) => who?.displayName ?? SITE_AUTHOR,
    },
    { title: 'When', dataIndex: 'createdAt', render: (value: string) => localTime(value) },
    {
      title: '',
      key: 'view',
      render: (_, row) => (
        <Button size="small" onClick={() => setOpen(row.number)} aria-label={`View revision ${row.number}`}>
          View
        </Button>
      ),
    },
  ];

  return (
    <Card title="Revisions" size="small" style={{ marginTop: 24 }}>
      {isError && <Alert type="error" role="alert" showIcon title={failure(error)} style={{ marginBottom: 16 }} />}
      <Table<RevisionListItem>
        rowKey="number"
        size="small"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'No revisions yet: one is saved at each submit and each edit of the published post.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          hideOnSinglePage: true,
          onChange: (next) => setPage(next - 1),
        }}
      />
      <RevisionViewer post={post} number={open} onClose={() => setOpen(undefined)} onRestored={onRestored} />
    </Card>
  );
}
