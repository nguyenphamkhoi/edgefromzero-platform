import { Alert, Button } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import type { ReplyView, ThreadView } from '../../types';
import { useHideReply, useRestoreReply } from '../api';
import { HideDialog } from './HideDialog';

export interface ReplyModerationProps {
  thread: ThreadView;
  reply: ReplyView;
}

/** FRM-08: a reply's Hide… or Restore for holders of `FORUM_MODERATE`; a deleted reply has neither. */
export function ReplyModeration({ thread, reply }: ReplyModerationProps) {
  const hide = useHideReply(thread.number, reply.number);
  const restore = useRestoreReply(thread.number, reply.number);
  const [hiding, setHiding] = useState(false);

  if (reply.deleted) return null;
  return (
    <>
      {reply.hidden ? (
        <Button size="small" loading={restore.isPending} onClick={() => restore.mutate(undefined)}>
          Restore
        </Button>
      ) : (
        <Button
          size="small"
          danger
          onClick={() => {
            hide.reset();
            setHiding(true);
          }}
        >
          Hide…
        </Button>
      )}
      {restore.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={restore.error instanceof ApiError ? restore.error.message : errorMessage(undefined)}
        />
      )}
      {hiding && (
        <HideDialog
          title={`Hide reply #${reply.number}`}
          idPrefix={`reply-${reply.number}-hide`}
          pending={hide.isPending}
          error={hide.error}
          onHide={(request) => hide.mutate(request, { onSuccess: () => setHiding(false) })}
          onClose={() => setHiding(false)}
        />
      )}
    </>
  );
}
