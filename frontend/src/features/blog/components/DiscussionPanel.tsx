import { Avatar, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { usePostDiscussion } from '../api';
import { relativeTime } from '../relativeTime';
import type { DiscussionReply, DiscussionThread, PublicPost } from '../types';

/** The name shown for a Reply whose author deleted their account. */
const DELETED_MEMBER = 'Deleted member';

/**
 * The `discussion` slot of the Post page (CMS-08): the Post's Discussion thread under the article, fetched once the
 * article has rendered (one query; the section keeps its height while it loads). It shows the newest Replies as plain
 * text and a link to the thread; the composer stays on the thread page, so nothing of the forum loads here.
 */
export function DiscussionPanel({ post }: { post: PublicPost }) {
  const discussion = usePostDiscussion(post.slug);
  if (discussion.isError) return null;
  return (
    <section
      aria-labelledby="post-discussion"
      aria-busy={discussion.isPending}
      style={{ marginTop: 32, minHeight: 96 }}
    >
      <Typography.Title level={2} id="post-discussion" style={{ fontSize: 20 }}>
        Discussion
      </Typography.Title>
      {discussion.isPending ? (
        <Typography.Paragraph type="secondary">Loading the discussion…</Typography.Paragraph>
      ) : discussion.data.thread ? (
        <ThreadSummary thread={discussion.data.thread} />
      ) : (
        <Typography.Paragraph type="secondary">Discussion opens shortly.</Typography.Paragraph>
      )}
    </section>
  );
}

function ThreadSummary({ thread }: { thread: DiscussionThread }) {
  const count = `${thread.replyCount} ${thread.replyCount === 1 ? 'reply' : 'replies'}`;
  return (
    <>
      {thread.locked && <Typography.Paragraph type="secondary">Discussion closed.</Typography.Paragraph>}
      {thread.latestReplies.length > 0 && (
        <ol aria-label="Latest replies" style={{ listStyle: 'none', padding: 0, margin: '0 0 16px' }}>
          {thread.latestReplies.map((reply) => (
            <ReplyItem key={reply.number} reply={reply} />
          ))}
        </ol>
      )}
      <Link to={thread.url}>
        {thread.locked ? 'Read the discussion' : 'Join the discussion'} ({count})
      </Link>
    </>
  );
}

function ReplyItem({ reply }: { reply: DiscussionReply }) {
  const name = reply.author?.displayName ?? DELETED_MEMBER;
  return (
    <li style={{ display: 'flex', gap: 12, marginBottom: 12 }}>
      <Avatar src={reply.author?.avatarUrl ?? undefined} alt="" aria-hidden>
        {name.charAt(0).toUpperCase()}
      </Avatar>
      <div style={{ minWidth: 0 }}>
        <Typography.Text strong>{name}</Typography.Text>{' '}
        <Typography.Text type="secondary">
          <time dateTime={reply.createdAt} title={new Date(reply.createdAt).toLocaleString()}>
            {relativeTime(reply.createdAt)}
          </time>
        </Typography.Text>
        <Typography.Paragraph style={{ marginBottom: 0, overflowWrap: 'anywhere' }}>
          {reply.excerpt}
        </Typography.Paragraph>
      </div>
    </li>
  );
}
