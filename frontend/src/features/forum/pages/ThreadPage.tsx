import { Alert, Button, Divider, Space, Tag, Typography } from 'antd';
import { Suspense, useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { ForumWriteGroup } from '../../../app/groups/lazyGroups';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAuthStore } from '../../../shared/auth/authStore';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { RichTextView } from '../../../shared/richtext/RichTextView';
import { useThread, useThreadViewPing } from '../api';
import { AuthorName } from '../components/AuthorName';
import { canEditThread, replies, threadPath, views } from '../threadRules';
import type { ThreadView } from '../types';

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
          {thread.editedAt && ' · edited'}
        </Typography.Text>
        {thread.pinned !== 'NONE' && <Tag color="gold">Pinned</Tag>}
        {thread.locked && <Tag>Locked</Tag>}
        {thread.solved && <Tag color="green">Solved</Tag>}
      </Space>
    </>
  );
}

/**
 * FRM-03: `/forum/t/<number>/<slug>`. The number is the key: a wrong or missing slug (or a trailing slash) is replaced
 * by the canonical address (Phase 2 decision 16). The edit dialog comes from the lazy group `forum-write`; the replies
 * section is the slot FRM-04 fills.
 */
export function ThreadPage() {
  const params = useParams();
  const number = Number(params.number);
  const location = useLocation();
  const navigate = useNavigate();
  const user = useAuthStore((s) => s.user);
  const { data: thread, isPending, isError, error } = useThread(number);
  const [editing, setEditing] = useState(false);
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

  return (
    <article>
      <ThreadHeader thread={thread} />
      <Divider />
      <RichTextView html={thread.bodyHtml} />
      <Space size="middle" style={{ marginTop: 16 }}>
        <Typography.Text type="secondary">
          {replies(thread.replyCount)} · {views(thread.viewCount)}
        </Typography.Text>
        {canEditThread(user, thread, openedAt) && <Button onClick={() => setEditing(true)}>Edit</Button>}
      </Space>
      {editing && (
        <Suspense fallback={<PageSpinner />}>
          <ForumWriteGroup page="edit" thread={thread} onClose={() => setEditing(false)} />
        </Suspense>
      )}
      <Divider />
      <section aria-label="Replies" id="replies" data-reply-slot="">
        <Typography.Title level={3}>Replies</Typography.Title>
        {thread.replyCount === 0 && <Typography.Text type="secondary">No replies yet.</Typography.Text>}
      </section>
    </article>
  );
}
