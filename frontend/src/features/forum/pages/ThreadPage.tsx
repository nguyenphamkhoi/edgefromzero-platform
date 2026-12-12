import { Alert, Button, Divider, Space, Tag, Typography } from 'antd';
import { Suspense, useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { ForumWriteGroup } from '../../../app/groups/lazyGroups';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { Can } from '../../../shared/auth/Can';
import { hasPerm, useAuthStore } from '../../../shared/auth/authStore';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { quoteHtml, type QuoteSource } from '../../../shared/richtext/quote';
import { RichTextView } from '../../../shared/richtext/RichTextView';
import { PENDING_NOTICE } from '../antiSpam';
import { useThread, useThreadViewPing } from '../api';
import { AcceptedAnswer } from '../components/AcceptedAnswer';
import { AuthorName } from '../components/AuthorName';
import { EditedMarker } from '../components/EditedMarker';
import type { ComposerQuote } from '../components/ReplyComposer';
import { ReplyList, type ReplyActions } from '../components/ReplyList';
import { QuotablePost } from '../components/QuotablePost';
import { ReportButton } from '../report/components/ReportButton';
import { WatchControl } from '../components/WatchControl';
import { ThreadReactionBar } from '../components/ReactionBar';
import { TagChips } from '../components/TagChips';
import { firstUnreadPath } from '../readTracking';
import { canEditThread, replies, replyPage, threadPath, views } from '../threadRules';
import type { ReplyView, ThreadView } from '../types';

/** One view ping per page load and thread (React's development double effects included). */
function useViewPing(number: number, loaded: boolean) {
  const ping = useThreadViewPing();
  const pinged = useRef<number | null>(null);
  const { mutate } = ping;
  useEffect(() => {
    if (!loaded || pinged.current === number) return;
    pinged.current = number;
    mutate(number);
  }, [loaded, number, mutate]);
}

function ThreadHeader({ thread }: { thread: ThreadView }) {
  return (
    <>
      <Typography.Text type="secondary">
        <Link to="/forum">Forum</Link> / <Link to={`/forum/c/${thread.category.slug}`}>{thread.category.name}</Link>
      </Typography.Text>
      <Typography.Title level={2} style={{ marginTop: 4 }}>
        {thread.title}
      </Typography.Title>
      <Space size="small" wrap>
        <Typography.Text type="secondary">
          <AuthorName author={thread.author} /> · {new Date(thread.createdAt).toLocaleString()}
          <EditedMarker thread={thread} author={thread.author} editedAt={thread.editedAt} />
        </Typography.Text>
        {thread.pinned !== 'NONE' && <Tag color="gold">Pinned</Tag>}
        {thread.locked && <Tag>Locked</Tag>}
        {thread.solved && <Tag color="green">Solved</Tag>}
        <TagChips tags={thread.tags} />
        {thread.firstUnread && (
          <Link to={firstUnreadPath(thread.number, thread.slug, thread.firstUnread)}>Jump to first unread</Link>
        )}
      </Space>
      {thread.hidden && (
        <Alert
          type="warning"
          showIcon
          title="Hidden"
          description="Members do not see this thread; moderators can restore it."
          style={{ marginTop: 12 }}
        />
      )}
      {thread.pending && (
        <Alert
          type="info"
          role="status"
          showIcon
          title="Waiting for a Moderator"
          description={PENDING_NOTICE}
          style={{ marginTop: 12 }}
        />
      )}
    </>
  );
}

/** FRM-08: a reply's Hide… or Restore, from the lazy group `forum-write`. */
function moderateReply(thread: ThreadView, reply: ReplyView) {
  return (
    <Suspense fallback={null}>
      <ForumWriteGroup page="moderate-reply" thread={thread} reply={reply} />
    </Suspense>
  );
}

/** The reply page from `?page=` (from 1), or the page of `#reply-<n>` when the address names no page. */
function usePage(): [number, (page: number) => void] {
  const [params, setParams] = useSearchParams();
  const { hash } = useLocation();
  const anchored = /^#reply-(\d+)$/.exec(hash);
  const fromParam = Number.parseInt(params.get('page') ?? '', 10);
  const page = fromParam > 0 ? fromParam : anchored ? replyPage(Number(anchored[1])) : 1;
  const setPage = (next: number) => {
    const search = new URLSearchParams(params);
    if (next > 1) search.set('page', String(next));
    else search.delete('page');
    setParams(search);
  };
  return [page, setPage];
}

/**
 * FRM-03: `/forum/t/<number>/<slug>`. The number is the key: a wrong or missing slug (or a trailing slash) is replaced
 * by the canonical address (Phase 2 decision 16). The edit dialogs and the reply composer come from the lazy group
 * `forum-write`. FRM-04: the replies, 20 a page, with Reply and Quote for members who may write (moderators in a locked
 * thread too). FRM-08: the moderation tools from `forum-write` behind `<Can perm="FORUM_MODERATE">`.
 */
export function ThreadPage() {
  const params = useParams();
  const number = Number(params.number);
  const location = useLocation();
  const navigate = useNavigate();
  const user = useAuthStore((s) => s.user);
  const { data: thread, isPending, isError, error } = useThread(number);
  const [editing, setEditing] = useState(false);
  const [editingReply, setEditingReply] = useState<ReplyView | null>(null);
  const [replyTo, setReplyTo] = useState<number | null>(null);
  const [quote, setQuote] = useState<ComposerQuote | null>(null);
  const [page, setPage] = usePage();
  // The edit button's window is judged when the page opens; the server checks again on save.
  const [openedAt] = useState(() => Date.now());
  usePageTitle(thread?.title ?? 'Forum');
  useViewPing(number, thread !== undefined);

  useEffect(() => {
    if (!thread) return;
    const canonical = threadPath(thread.number, thread.slug);
    if (location.pathname !== canonical) {
      navigate({ pathname: canonical, search: location.search, hash: location.hash }, { replace: true });
    }
  }, [thread, location.pathname, location.search, location.hash, navigate]);

  if (!Number.isSafeInteger(number) || number < 1 || (error instanceof ApiError && error.code === 'THREAD_NOT_FOUND')) {
    return (
      <>
        <Typography.Title level={2}>Thread not found</Typography.Title>
        <Typography.Paragraph>
          {errorMessage('THREAD_NOT_FOUND')} <Link to="/forum">Back to the forum</Link>
        </Typography.Paragraph>
      </>
    );
  }
  if (isPending) return <PageSpinner />;
  if (isError || !thread) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={error instanceof ApiError ? error.message : errorMessage(undefined)}
      />
    );
  }

  const mayReply = hasPerm(user, 'FORUM_PARTICIPATE') && (!thread.locked || hasPerm(user, 'FORUM_MODERATE'));
  const toComposer = () => document.getElementById('reply-composer')?.scrollIntoView?.({ block: 'center' });
  const actions: ReplyActions | undefined = mayReply
    ? {
        onReply: (replyNumber) => {
          setReplyTo(replyNumber);
          toComposer();
        },
        onQuote: (source: QuoteSource, text: string) => {
          setQuote((current) => ({ id: (current?.id ?? 0) + 1, html: quoteHtml(source, text) }));
          toComposer();
        },
      }
    : undefined;
  const firstPost: QuoteSource | null = thread.author
    ? { handle: thread.author.handle, link: threadPath(thread.number, thread.slug) }
    : null;

  return (
    <article>
      <ThreadHeader thread={thread} />
      <WatchControl thread={thread.number} />
      <Can perm="FORUM_MODERATE">
        <Suspense fallback={null}>
          <div style={{ marginTop: 12 }}>
            <ForumWriteGroup page="moderate" thread={thread} />
          </div>
        </Suspense>
      </Can>
      <Divider />
      <QuotablePost
        source={firstPost}
        onQuote={actions?.onQuote}
        actions={
          <>
            <ThreadReactionBar thread={thread} />
            <Typography.Text type="secondary">
              {replies(thread.replyCount)} · {views(thread.viewCount)}
            </Typography.Text>
            {canEditThread(user, thread, openedAt) && <Button onClick={() => setEditing(true)}>Edit</Button>}
            {!thread.hidden && (
              <ReportButton
                targetType="THREAD"
                targetId={thread.id}
                ownerId={thread.author?.id}
                title="Report this thread"
              />
            )}
          </>
        }
      >
        <RichTextView html={thread.bodyHtml} />
      </QuotablePost>
      <AcceptedAnswer thread={thread} />
      {editing && (
        <Suspense fallback={<PageSpinner />}>
          <ForumWriteGroup page="edit" thread={thread} onClose={() => setEditing(false)} />
        </Suspense>
      )}
      <Divider />
      <section aria-label="Replies" id="replies">
        <Typography.Title level={3}>Replies</Typography.Title>
        <ReplyList
          thread={thread}
          page={page}
          onPage={setPage}
          actions={actions}
          onEdit={setEditingReply}
          moderation={hasPerm(user, 'FORUM_MODERATE') ? (reply) => moderateReply(thread, reply) : undefined}
        />
        {mayReply && (
          <Suspense fallback={<PageSpinner />}>
            <ForumWriteGroup
              page="reply"
              thread={thread}
              replyTo={replyTo}
              onClearReplyTo={() => setReplyTo(null)}
              quote={quote}
              onPosted={(reply) =>
                navigate({ search: `?page=${replyPage(reply.number)}`, hash: `reply-${reply.number}` })
              }
            />
          </Suspense>
        )}
        {!mayReply && thread.locked && (
          <Typography.Paragraph type="secondary" style={{ marginTop: 16 }}>
            This thread is locked, so it takes no new replies.
          </Typography.Paragraph>
        )}
        {!user && !thread.locked && (
          <Typography.Paragraph style={{ marginTop: 16 }}>
            <Link to={`/login?next=${encodeURIComponent(location.pathname + location.search)}`}>Log in</Link> to reply.
          </Typography.Paragraph>
        )}
        {user && !hasPerm(user, 'FORUM_PARTICIPATE') && !thread.locked && (
          <Typography.Paragraph type="secondary" style={{ marginTop: 16 }}>
            Verify your email address to reply in the forum.
          </Typography.Paragraph>
        )}
      </section>
      {editingReply && (
        <Suspense fallback={<PageSpinner />}>
          <ForumWriteGroup
            page="edit-reply"
            thread={thread}
            reply={editingReply}
            onClose={() => setEditingReply(null)}
          />
        </Suspense>
      )}
    </article>
  );
}
