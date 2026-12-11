import { Button } from 'antd';
import { Suspense, useRef, useState } from 'react';
import { ForumWriteGroup } from '../../../app/groups/lazyGroups';
import { useAuthStore } from '../../../shared/auth/authStore';
import { canReadHistory } from '../threadRules';
import type { ThreadAuthor, ThreadView } from '../types';

interface EditedMarkerProps {
  thread: ThreadView;
  /** The edited reply's number; absent for the first post. */
  replyNumber?: number;
  author: ThreadAuthor | null | undefined;
  editedAt: string | null | undefined;
}

/**
 * FRM-09: " · edited <time>" beside a post's date, shown to everyone once a post was edited more than five minutes after
 * it was posted. For the post's author and moderators it opens the edit history (`HistoryDialog`, from the lazy group
 * `forum-write`); focus goes back to the marker when the dialog closes.
 */
export function EditedMarker({ thread, replyNumber, author, editedAt }: EditedMarkerProps) {
  const user = useAuthStore((s) => s.user);
  const [open, setOpen] = useState(false);
  const trigger = useRef<HTMLButtonElement>(null);
  if (!editedAt) return null;

  const label = `edited ${new Date(editedAt).toLocaleString()}`;
  if (!canReadHistory(user, author)) return <> · {label}</>;

  function close() {
    setOpen(false);
    trigger.current?.focus();
  }

  return (
    <>
      {' · '}
      <Button
        ref={trigger}
        type="link"
        size="small"
        aria-haspopup="dialog"
        title="Show the edit history"
        style={{ padding: 0, height: 'auto' }}
        onClick={() => setOpen(true)}
      >
        {label}
      </Button>
      {open && (
        <Suspense fallback={null}>
          <ForumWriteGroup page="history" thread={thread} replyNumber={replyNumber ?? null} onClose={close} />
        </Suspense>
      )}
    </>
  );
}
