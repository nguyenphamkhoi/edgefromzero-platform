import { Alert, Button, Space } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import type { ThreadView } from '../../types';
import { useHideThread, useRestoreThread, useSetThreadLock, useSetThreadPin } from '../api';
import type { PinScope } from '../types';
import { HideDialog } from './HideDialog';
import { MoveThreadDialog } from './MoveThreadDialog';

const PIN_LABELS: Record<PinScope, string> = { CATEGORY: 'Pin in category', GLOBAL: 'Pin everywhere', NONE: 'Unpin' };
const PIN_ORDER: PinScope[] = ['CATEGORY', 'GLOBAL', 'NONE'];

export interface ModeratorMenuProps {
  thread: ThreadView;
}

/**
 * FRM-08: the thread page's moderation tools for holders of `FORUM_MODERATE` (the page gates it with `<Can>`, the
 * server checks again): pin in the Category or everywhere, lock, move to another Category, hide or restore.
 */
export function ModeratorMenu({ thread }: ModeratorMenuProps) {
  const pin = useSetThreadPin(thread.number);
  const lock = useSetThreadLock(thread.number);
  const hide = useHideThread(thread.number);
  const restore = useRestoreThread(thread.number);
  const [dialog, setDialog] = useState<'move' | 'hide' | null>(null);
  const failed = pin.error ?? lock.error ?? restore.error;

  function resetErrors() {
    pin.reset();
    lock.reset();
    restore.reset();
  }

  return (
    <div>
      <Space role="toolbar" aria-label="Moderation" wrap size="small">
        {PIN_ORDER.filter((scope) => scope !== thread.pinned).map((scope) => (
          <Button
            key={scope}
            size="small"
            loading={pin.isPending && pin.variables?.scope === scope}
            onClick={() => {
              resetErrors();
              pin.mutate({ scope });
            }}
          >
            {PIN_LABELS[scope]}
          </Button>
        ))}
        <Button
          size="small"
          loading={lock.isPending}
          onClick={() => {
            resetErrors();
            lock.mutate({ locked: !thread.locked });
          }}
        >
          {thread.locked ? 'Unlock' : 'Lock'}
        </Button>
        <Button size="small" onClick={() => setDialog('move')}>
          Move…
        </Button>
        {thread.hidden ? (
          <Button
            size="small"
            loading={restore.isPending}
            onClick={() => {
              resetErrors();
              restore.mutate(undefined);
            }}
          >
            Restore
          </Button>
        ) : (
          <Button
            size="small"
            danger
            onClick={() => {
              hide.reset();
              setDialog('hide');
            }}
          >
            Hide…
          </Button>
        )}
      </Space>
      {failed && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={failed instanceof ApiError ? failed.message : errorMessage(undefined)}
          style={{ marginTop: 8 }}
        />
      )}
      {dialog === 'move' && <MoveThreadDialog thread={thread} onClose={() => setDialog(null)} />}
      {dialog === 'hide' && (
        <HideDialog
          title="Hide thread"
          idPrefix="thread-hide"
          pending={hide.isPending}
          error={hide.error}
          onHide={(request) => hide.mutate(request, { onSuccess: () => setDialog(null) })}
          onClose={() => setDialog(null)}
        />
      )}
    </div>
  );
}
