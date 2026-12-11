import { Alert, Button, Input, Modal, Space, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { useSharePostPreview } from '../api';
import type { PostView } from '../types';

interface SharePreviewDialogProps {
  post: PostView;
  unsaved: boolean;
  onClose: () => void;
}

function SharePreviewDialog({ post, unsaved, onClose }: SharePreviewDialogProps) {
  const share = useSharePostPreview(post.id);
  const [copy, setCopy] = useState<'idle' | 'copied' | 'failed'>('idle');
  const link = share.data;

  function copyLink(url: string) {
    if (!navigator.clipboard) {
      setCopy('failed');
      return;
    }
    navigator.clipboard.writeText(url).then(
      () => setCopy('copied'),
      () => setCopy('failed'),
    );
  }

  return (
    <Modal
      title="Share preview"
      open
      onCancel={onClose}
      destroyOnHidden
      footer={
        link ? (
          <Button onClick={onClose}>Close</Button>
        ) : (
          <Space>
            <Button onClick={onClose}>Cancel</Button>
            <Button type="primary" loading={share.isPending} onClick={() => share.mutate()}>
              Create link
            </Button>
          </Space>
        )
      }
    >
      {share.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={share.error instanceof ApiError ? share.error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      {link ? (
        <>
          <label htmlFor="preview-link-url">Preview link</label>
          <Space.Compact style={{ width: '100%', margin: '4px 0 12px' }}>
            <Input id="preview-link-url" readOnly value={link.url} onFocus={(e) => e.target.select()} />
            <Button onClick={() => copyLink(link.url)}>
              {copy === 'copied' ? 'Copied' : copy === 'failed' ? 'Copy failed' : 'Copy link'}
            </Button>
          </Space.Compact>
          <Typography.Paragraph role="status">
            Shows revision {link.revisionNumber} until{' '}
            <time dateTime={link.expiresAt}>{formatInZone(link.expiresAt)}</time>. Anyone with the link can read it
            without signing in. This link is shown only now.
          </Typography.Paragraph>
        </>
      ) : (
        <>
          {unsaved && (
            <Alert
              type="warning"
              showIcon
              title="You have unsaved changes. The link shows the last saved version; save first to include them."
              style={{ marginBottom: 16 }}
            />
          )}
          <Typography.Paragraph>
            The link shows the post as it is saved now, for 7 days, hidden from search engines. Later edits do not
            change it.
          </Typography.Paragraph>
        </>
      )}
      <Typography.Paragraph type="secondary">
        A new link replaces the earlier links of this post: they stop working.
      </Typography.Paragraph>
    </Modal>
  );
}

interface SharePreviewButtonProps {
  post: PostView;
  /** The form holds changes that are not saved yet: the dialog warns that the link shows the saved version. */
  unsaved: boolean;
}

/**
 * CMS-15 on the post editor: a Preview link of the saved post, shown once with its expiry and Revision number. Anyone
 * holding it reads that Revision for 7 days at `/preview`.
 */
export function SharePreviewButton({ post, unsaved }: SharePreviewButtonProps) {
  const [open, setOpen] = useState(false);
  return (
    <Can perm="POST_WRITE">
      <Button onClick={() => setOpen(true)}>Share preview</Button>
      {open && <SharePreviewDialog post={post} unsaved={unsaved} onClose={() => setOpen(false)} />}
    </Can>
  );
}
