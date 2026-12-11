import { Alert, Empty, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useGotchas } from '../api';
import { Pager } from '../components/Pager';
import { POSTS_PAGE_SIZE, postPath } from '../types';
import { usePageParam } from '../usePageParam';

function day(iso: string): string {
  return new Date(iso).toLocaleDateString('en-GB', { dateStyle: 'long' });
}

/**
 * `/gotchas/` (CMS-05): every Published Gotcha, newest first, 20 a page. Each entry is titled with its Error text,
 * quoted verbatim as plain text in a code element (never the Post's title), and links to the Post.
 */
export function GotchasPage() {
  usePageTitle('Gotchas');
  const { page, show } = usePageParam();
  const gotchas = useGotchas(page - 1, POSTS_PAGE_SIZE);

  return (
    <section style={{ maxWidth: 760, margin: '0 auto' }}>
      <Typography.Title level={1}>Gotchas</Typography.Title>
      <Typography.Paragraph>
        Each error is quoted verbatim, so pasting it into search finds the fix.
      </Typography.Paragraph>
      {gotchas.isPending && <PageSpinner />}
      {gotchas.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={gotchas.error instanceof ApiError ? gotchas.error.message : errorMessage(undefined)}
        />
      )}
      {gotchas.data && gotchas.data.items.length === 0 && <Empty description="None logged yet." />}
      {gotchas.data && gotchas.data.items.length > 0 && (
        <>
          <ul style={{ listStyle: 'none', margin: 0, padding: 0 }}>
            {gotchas.data.items.map((entry) => (
              <li key={entry.slug} style={{ margin: '0 0 24px' }}>
                <article>
                  <Typography.Title level={3} style={{ marginBottom: 4, fontSize: 18 }}>
                    <Link to={postPath(entry.slug)}>
                      <code style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>{entry.errorText}</code>
                    </Link>
                  </Typography.Title>
                  <Typography.Text type="secondary">
                    <time dateTime={entry.publishedAt}>{day(entry.publishedAt)}</time>
                  </Typography.Text>
                  <Typography.Paragraph style={{ margin: '8px 0' }}>{entry.excerpt}</Typography.Paragraph>
                </article>
              </li>
            ))}
          </ul>
          <Pager page={page} pageSize={POSTS_PAGE_SIZE} total={gotchas.data.total} onChange={show} />
        </>
      )}
    </section>
  );
}
