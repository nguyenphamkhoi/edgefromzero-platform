import { Card, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { RichTextView } from '../../../shared/richtext/RichTextView';
import { replyPath } from '../threadRules';
import type { ThreadView } from '../types';
import { AuthorName } from './AuthorName';

/**
 * FRM-07: the thread's Accepted answer under the first post, with a link to the reply in the list. Shown whenever one is
 * set, also after the category left Q&A mode.
 */
export function AcceptedAnswer({ thread }: { thread: ThreadView }) {
  const answer = thread.acceptedAnswer;
  if (!answer) return null;
  return (
    <section aria-label="Accepted answer" style={{ marginTop: 16 }}>
      <Card
        size="small"
        title={<Typography.Text type="success">Accepted answer</Typography.Text>}
        extra={<Link to={replyPath(thread.number, thread.slug, answer.number)}>Go to reply #{answer.number}</Link>}
      >
        <Typography.Text type="secondary">
          <AuthorName author={answer.author} fallback="Deleted member" /> ·{' '}
          {new Date(answer.createdAt).toLocaleString()}
        </Typography.Text>
        <RichTextView html={answer.bodyHtml} />
      </Card>
    </section>
  );
}
