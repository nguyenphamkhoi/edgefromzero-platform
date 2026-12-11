import { Button, Space, Tooltip, Typography } from 'antd';
import { useId, type CSSProperties } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { hasPerm, useAuthStore } from '../../../shared/auth/authStore';
import { useToggleReplyReaction, useToggleThreadReaction } from '../api';
import { REACTION_KINDS } from '../reactions';
import type { ReactionKind, Reactions, ReplyView, ThreadView } from '../types';

interface ReactionBarProps {
  reactions: Reactions;
  /** The post's author; null for a system thread, which takes Reactions from everyone. */
  authorId: string | null | undefined;
  onToggle: (kind: ReactionKind) => void;
  /** The last toggle's error; the counts are already rolled back. */
  error: Error | null;
}

/** Read by screen readers, not shown. */
const VISUALLY_HIDDEN: CSSProperties = {
  position: 'absolute',
  width: 1,
  height: 1,
  overflow: 'hidden',
  clip: 'rect(0 0 0 0)',
  whiteSpace: 'nowrap',
};

function countLabel(count: number): string {
  return count === 1 ? '1 reaction' : `${count} reactions`;
}

/**
 * FRM-06: the five Reactions under a Forum post, each with its count and pressed when the caller holds it. A member who
 * may write toggles them; on their own post the buttons are disabled with a tooltip, a member who cannot write yet sees
 * them disabled too, and a guest's press goes to the login page. The backend checks again.
 */
export function ReactionBar({ reactions, authorId, onToggle, error }: ReactionBarProps) {
  const user = useAuthStore((s) => s.user);
  const location = useLocation();
  const navigate = useNavigate();
  const reasonId = useId();
  const own = user !== null && authorId === user.id;
  const mayWrite = hasPerm(user, 'FORUM_PARTICIPATE');
  const reason = !user
    ? 'Log in to react.'
    : own
      ? errorMessage('OWN_POST_REACTION')
      : mayWrite
        ? undefined
        : 'Verify your email address to react in the forum.';
  const disabled = user !== null && reason !== undefined;

  const press = (kind: ReactionKind) => {
    if (!user) {
      navigate(`/login?next=${encodeURIComponent(location.pathname + location.search + location.hash)}`);
      return;
    }
    onToggle(kind);
  };

  return (
    <Space size={4} wrap role="group" aria-label="Reactions">
      {REACTION_KINDS.map(({ kind, sign, name }) => {
        const count = reactions.counts[kind];
        const pressed = reactions.mine.includes(kind);
        // A disabled button fires no pointer events, so its tooltip hangs on a wrapper.
        return (
          <Tooltip key={kind} title={reason ?? name}>
            <span style={{ display: 'inline-block', cursor: disabled ? 'not-allowed' : undefined }}>
              <Button
                size="small"
                type={pressed ? 'primary' : 'default'}
                ghost={pressed}
                aria-pressed={pressed}
                aria-label={`${name}, ${countLabel(count)}`}
                aria-describedby={reason ? reasonId : undefined}
                disabled={disabled}
                style={disabled ? { pointerEvents: 'none' } : undefined}
                onClick={() => press(kind)}
              >
                <span aria-hidden="true">
                  {sign} {count}
                </span>
              </Button>
            </span>
          </Tooltip>
        );
      })}
      {reason && (
        <span id={reasonId} style={VISUALLY_HIDDEN}>
          {reason}
        </span>
      )}
      {error && (
        <Typography.Text type="danger" role="alert">
          {error instanceof ApiError ? error.message : errorMessage(undefined)}
        </Typography.Text>
      )}
    </Space>
  );
}

/** The first post's Reaction bar. */
export function ThreadReactionBar({ thread }: { thread: ThreadView }) {
  const toggle = useToggleThreadReaction(thread.number);
  return (
    <ReactionBar
      reactions={thread.reactions}
      authorId={thread.author?.id}
      onToggle={toggle.mutate}
      error={toggle.error}
    />
  );
}

/** A reply's Reaction bar. */
export function ReplyReactionBar({ thread, reply }: { thread: ThreadView; reply: ReplyView }) {
  const toggle = useToggleReplyReaction(thread.number, reply.number);
  return (
    <ReactionBar
      reactions={reply.reactions}
      authorId={reply.author?.id}
      onToggle={toggle.mutate}
      error={toggle.error}
    />
  );
}
