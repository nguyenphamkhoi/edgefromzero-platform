import { Button } from 'antd';
import { useRef, useState } from 'react';
import { hasPerm, useAuthStore } from '../../../../shared/auth/authStore';
import type { ReportTargetType } from '../types';
import { ReportDialog } from './ReportDialog';

export interface ReportButtonProps {
  targetType: ReportTargetType;
  targetId: string;
  /** The author of the content, or the member themselves; null for a system thread or a deleted account. */
  ownerId: string | null | undefined;
  /** The dialog's title: "Report this thread", "Report reply #3", "Report @bob". */
  title: string;
}

/**
 * FRM-12: the "Report" action for members who may take part in the forum (a Mute does not stop reporting), never on
 * their own content or profile; the server checks both again.
 */
export function ReportButton({ targetType, targetId, ownerId, title }: ReportButtonProps) {
  const user = useAuthStore((s) => s.user);
  const [open, setOpen] = useState(false);
  const button = useRef<HTMLButtonElement>(null);
  if (!user || !hasPerm(user, 'FORUM_PARTICIPATE') || ownerId === user.id) return null;
  // The dialog unmounts on close, so the focus goes back to this button by hand.
  const close = () => {
    setOpen(false);
    button.current?.focus();
  };
  return (
    <>
      <Button ref={button} size="small" type="text" onClick={() => setOpen(true)} aria-haspopup="dialog">
        Report
      </Button>
      {open && <ReportDialog targetType={targetType} targetId={targetId} title={title} onClose={close} />}
    </>
  );
}
