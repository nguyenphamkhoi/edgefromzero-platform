import { Alert, Button, Pagination, Popconfirm, Space, Tag, Typography } from 'antd';
import { useEffect, useState, type ReactNode } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAuthStore } from '../../../shared/auth/authStore';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import type { QuoteSource } from '../../../shared/richtext/quote';
import { RichTextView } from '../../../shared/richtext/RichTextView';
import { useDeleteReply, useReplies } from '../api';
import { canAcceptAnswer, canDeleteReply, canEditReply, replyPage, replyPath } from '../threadRules';
import { REPLIES_PAGE_SIZE, type ReplyView, type ThreadView } from '../types';
import { useThreadSeen } from '../useThreadSeen';
import { ReportButton } from '../report/components/ReportButton';
import { AcceptAnswerButton } from './AcceptAnswerButton';
import { AuthorName } from './AuthorName';
import { EditedMarker } from './EditedMarker';
import { QuotablePost } from './QuotablePost';
import { ReplyReactionBar } from './ReactionBar';

/** What a member who may reply can do on a reply; absent for guests and in a locked thread. */
export interface ReplyActions {
  onReply: (replyNumber: number) => void;
  onQuote: (source: QuoteSource, text: string) => void;
}

interface ReplyListProps {
  thread: ThreadView;
  /** From 1. */
  page: number;
  onPage: (page: number) => void;
  actions?: ReplyActions;
  /** Opens the edit dialog of a reply (from the lazy group `forum-write`). */
  onEdit: (reply: ReplyView) => void;
  /** FRM-08: a reply's moderation buttons, for holders of `FORUM_MODERATE` only. */
  moderation?: (reply: ReplyView) => ReactNode;
}

/** Scrolls to `#reply-<n>` once the page holding it is shown. */
function useReplyAnchor(loaded: boolean) {
  const { hash } = useLocation();
  useEffect(() => {
    if (!loaded || !/^#reply-\d+$/.test(hash)) return;
    document.getElementById(hash.slice(1))?.scrollIntoView?.({ block: 'start' });
  }, [loaded, hash]);
}

function ReplyItem({
  thread,
  reply,
  shown,
  actions,
  onEdit,
  openedAt,
  moderation,
}: {
  thread: ThreadView;
  reply: ReplyView;
  /** The numbers on this page, so a "reply to" link stays on the page when it can. */
  shown: Set<number>;
  actions?: ReplyActions;
  onEdit: (reply: ReplyView) => void;
  openedAt: number;
  moderation?: (reply: ReplyView) => ReactNode;
}) {
  const user = useAuthStore((s) => s.user);
  const remove = useDeleteReply(thread.number);
  const target = reply.replyToNumber;
  const accepted = !reply.deleted && thread.acceptedAnswer?.number === reply.number;
  const source: QuoteSource | null =
    reply.deleted || !reply.author
      ? null
      : { handle: reply.author.handle, link: replyPath(thread.number, thread.slug, reply.number) };

  // A reply that waits for a Moderator (FRM-14) is shown to its author only, without actions.
  const buttons = reply.pending ? null : (
    <>
      <ReplyReactionBar thread={thread} reply={reply} />
      {actions && !reply.deleted && (
        <Button size="small" onClick={() => actions.onReply(reply.number)}>
          Reply
        </Button>
      )}
      {canEditReply(user, reply, openedAt) && (
        <Button size="small" onClick={() => onEdit(reply)}>
          Edit
        </Button>
      )}
      {canAcceptAnswer(user, thread, reply) && (
        <AcceptAnswerButton threadNumber={thread.number} replyNumber={reply.number} accepted={accepted} />
      )}
      {canDeleteReply(user, reply) && (
        <Popconfirm
          title="Delete this reply?"
          okText="Yes, delete"
          cancelText="Keep it"
          onConfirm={() => remove.mutate(reply.number)}
        >
          <Button size="small" danger loading={remove.isPending}>
            Delete
          </Button>
        </Popconfirm>
      )}
      {!reply.hidden && (
        <ReportButton
          targetType="REPLY"
          targetId={reply.id}
          ownerId={reply.author?.id}
          title={`Report reply #${reply.number}`}
        />
      )}
      {moderation?.(reply)}
    </>
  );

  return (
    <article
      id={`reply-${reply.number}`}
      aria-label={`Reply #${reply.number}`}
      style={{ padding: '12px 0', borderTop: '1px solid #f0f0f0' }}
    >
      <Typography.Text type="secondary">
        #{reply.number} · {reply.deleted ? 'deleted' : <AuthorName author={reply.author} fallback="Deleted member" />} ·{' '}
        {new Date(reply.createdAt).toLocaleString()}
        <EditedMarker thread={thread} replyNumber={reply.number} author={reply.author} editedAt={reply.editedAt} />
        {accepted && (
          <>
            {' '}
            <Tag color="green">Accepted answer</Tag>
          </>
        )}
        {target != null && (
          <>
            {' · '}
            <Link
              to={{
                search: shown.has(target) ? undefined : `?page=${replyPage(target)}`,
                hash: `reply-${target}`,
              }}
            >
              reply to #{target}
            </Link>
          </>
        )}
      </Typography.Text>
      {remove.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={remove.error instanceof ApiError ? remove.error.message : errorMessage(undefined)}
        />
      )}
      {reply.hidden && (
        <Alert
          type="warning"
          showIcon
          title="Hidden"
          description="Members do not see this reply; moderators can restore it."
          style={{ marginTop: 8 }}
        />
      )}
      {reply.pending && (
        <Alert
          type="info"
          showIcon
          title="Waiting for a Moderator"
          description="Only you can see this reply until a Moderator approves it."
          style={{ marginTop: 8 }}
        />
      )}
      {reply.deleted ? (
        <Typography.Paragraph type="secondary" italic style={{ marginTop: 8 }}>
          This reply was deleted.
        </Typography.Paragraph>
      ) : (
        <QuotablePost source={source} onQuote={actions?.onQuote} actions={buttons}>
          <RichTextView html={reply.bodyHtml ?? ''} />
        </QuotablePost>
      )}
    </article>
  );
}

/**
 * FRM-04: the thread page's replies, 20 a page by number (`?page=`), each at `#reply-<number>`: hidden ones are left out
 * by the server (a moderator gets them flagged, under a "Hidden" banner, FRM-08), deleted ones show as a placeholder.
 * Reply, Quote, Edit and Delete show by ownership and permission; FRM-07 marks the Accepted answer and adds Accept
 * answer / Unaccept in a Q&A category.
 */
export function ReplyList({ thread, page, onPage, actions, onEdit, moderation }: ReplyListProps) {
  const { data, isPending, isError, error, isPlaceholderData } = useReplies(thread.number, page - 1);
  // The edit button's window is judged when the list opens; the server checks again on save.
  const [openedAt] = useState(() => Date.now());
  useReplyAnchor(data !== undefined);
  // FRM-15: a signed-in member's "seen" ping, once the end of the page's last reply is on screen.
  const user = useAuthStore((s) => s.user);
  const [pageEnd, setPageEnd] = useState<HTMLDivElement | null>(null);
  const highest = data && !isPlaceholderData ? (data.items.at(-1)?.number ?? (data.total === 0 ? 0 : null)) : null;
  useThreadSeen(thread.number, user ? highest : null, pageEnd);

  if (isPending) return <PageSpinner />;
  if (isError) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={error instanceof ApiError ? error.message : errorMessage(undefined)}
      />
    );
  }
  if (data.total === 0) {
    return (
      <div ref={setPageEnd}>
        <Typography.Text type="secondary">No replies yet.</Typography.Text>
      </div>
    );
  }

  const shown = new Set(data.items.map((reply) => reply.number));
  return (
    <Space orientation="vertical" size={0} style={{ width: '100%' }}>
      {data.items.map((reply) => (
        <ReplyItem
          key={reply.number}
          thread={thread}
          reply={reply}
          shown={shown}
          actions={actions}
          onEdit={onEdit}
          openedAt={openedAt}
          moderation={moderation}
        />
      ))}
      <div ref={setPageEnd} />
      {data.total > REPLIES_PAGE_SIZE && (
        <Pagination
          current={page}
          pageSize={REPLIES_PAGE_SIZE}
          total={data.total}
          showSizeChanger={false}
          onChange={onPage}
          style={{ marginTop: 16 }}
        />
      )}
    </Space>
  );
}
