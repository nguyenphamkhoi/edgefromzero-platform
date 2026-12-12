import { Alert, Button, Modal, Pagination, Space, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { RichTextView } from '../../../shared/richtext/RichTextView';
import { usePostRevisions } from '../api';
import { REVISIONS_PAGE_SIZE, type ForumRevisionView, type ThreadView } from '../types';
import { AuthorName } from './AuthorName';

export interface HistoryDialogProps {
  thread: ThreadView;
  /** The reply whose history is shown; null for the thread's first post. */
  replyNumber: number | null;
  onClose: () => void;
}

function Revision({ revision }: { revision: ForumRevisionView }) {
  return (
    <article aria-label={`Version ${revision.revision}`} style={{ padding: '12px 0', borderTop: '1px solid #f0f0f0' }}>
      <Typography.Text type="secondary">
        Version {revision.revision} · replaced {new Date(revision.editedAt).toLocaleString()} by{' '}
        {revision.editedBy ? <AuthorName author={revision.editedBy} /> : 'Deleted member'}
      </Typography.Text>
      {revision.title != null && (
        <Typography.Title level={4} style={{ marginTop: 8 }}>
          {revision.title}
        </Typography.Title>
      )}
      <RichTextView html={revision.bodyHtml} />
    </article>
  );
}

/**
 * FRM-09: the earlier versions of a thread's first post or of a reply, newest first, 20 a page, each with the account that
 * replaced it and when. For the post's author and moderators; the server answers `404` to anyone else. The dialog traps
 * focus while open; the marker that opened it takes the focus back.
 */
export function HistoryDialog({ thread, replyNumber, onClose }: HistoryDialogProps) {
  const [page, setPage] = useState(1);
  const { data, isPending, isError, error } = usePostRevisions(thread.number, replyNumber, page - 1);
  const title = replyNumber === null ? 'Edit history of the first post' : `Edit history of reply #${replyNumber}`;

  let content;
  if (isPending) content = <PageSpinner />;
  else if (isError) {
    content = (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={error instanceof ApiError ? error.message : errorMessage(undefined)}
      />
    );
  } else if (data.total === 0) {
    content = <Typography.Text type="secondary">No earlier versions.</Typography.Text>;
  } else {
    content = (
      <Space orientation="vertical" size={0} style={{ width: '100%' }}>
        {data.items.map((revision) => (
          <Revision key={revision.revision} revision={revision} />
        ))}
        {data.total > REVISIONS_PAGE_SIZE && (
          <Pagination
            current={page}
            pageSize={REVISIONS_PAGE_SIZE}
            total={data.total}
            showSizeChanger={false}
            onChange={setPage}
            style={{ marginTop: 16 }}
          />
        )}
      </Space>
    );
  }

  return (
    <Modal
      title={title}
      open
      width={800}
      onCancel={onClose}
      destroyOnHidden
      footer={<Button onClick={onClose}>Close</Button>}
    >
      {content}
    </Modal>
  );
}
