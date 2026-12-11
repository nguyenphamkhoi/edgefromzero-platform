import { Alert, Typography } from 'antd';
import { useEffect, useMemo, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { tokenFromHash } from '../../auth/tokenFromHash';
import { PostBody } from '../../blog/components/PostBody';
import { RepoTagLink } from '../../blog/components/RepoTagLink';
import { TableOfContents } from '../../blog/components/TableOfContents';
import { TopicLinks } from '../../blog/components/TopicLinks';
import { buildToc } from '../../blog/headings';
import { usePostPreview } from '../api';

/** Keeps search engines off the page while it is mounted (the API answer also says `X-Robots-Tag: noindex`). */
function useNoIndex() {
  useEffect(() => {
    const meta = document.createElement('meta');
    meta.name = 'robots';
    meta.content = 'noindex, nofollow';
    document.head.appendChild(meta);
    return () => meta.remove();
  }, []);
}

function day(iso: string): string {
  return new Date(iso).toLocaleDateString('en-GB', { dateStyle: 'long' });
}

function InvalidLink() {
  return (
    <div style={{ maxWidth: 560, margin: '0 auto' }}>
      <Typography.Title level={2}>This preview link is not valid</Typography.Title>
      <Typography.Paragraph>{errorMessage('PREVIEW_NOT_FOUND')} Ask the author for a new link.</Typography.Paragraph>
      <Link to="/">Go to the blog</Link>
    </div>
  );
}

/**
 * `/preview#token=…` (CMS-15): one Revision of a Post, in any status, for anyone holding the link. The token is read
 * from the fragment (never sent to a server in a URL, ADR 0026) and kept there, so the link works again on reload until
 * it expires. Rendered with the Post page's pieces under a banner; no view ping, no newsletter form, no discussion.
 */
export function PreviewPage() {
  useNoIndex();
  const { hash } = useLocation();
  const [token] = useState(() => tokenFromHash(hash));
  const preview = usePostPreview(token);
  usePageTitle(preview.data ? `Preview: ${preview.data.displayTitle}` : 'Preview');
  const toc = useMemo(() => (preview.data ? buildToc(preview.data.bodyHtml) : []), [preview.data]);

  if (!token) return <InvalidLink />;
  if (preview.isPending) return <PageSpinner />;
  if (preview.isError) {
    if (preview.error instanceof ApiError && (preview.error.status === 404 || preview.error.status === 400)) {
      return <InvalidLink />;
    }
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={preview.error instanceof ApiError ? preview.error.message : errorMessage(undefined)}
      />
    );
  }
  const data = preview.data;
  return (
    <article style={{ maxWidth: 760, margin: '0 auto' }}>
      <Alert
        type="warning"
        showIcon
        title={`Preview of revision ${data.revisionNumber}, not published`}
        description={
          <>
            Saved <time dateTime={data.revisionCreatedAt}>{day(data.revisionCreatedAt)}</time>. This link works until{' '}
            <time dateTime={data.expiresAt}>{day(data.expiresAt)}</time>.
          </>
        }
        style={{ marginBottom: 24 }}
      />
      <header>
        <Typography.Title level={1} style={{ marginBottom: 8 }}>
          {data.displayTitle}
        </Typography.Title>
        {data.kind === 'gotcha' && data.displayTitle !== data.title && (
          <Typography.Paragraph type="secondary">{data.title}</Typography.Paragraph>
        )}
        <Typography.Paragraph type="secondary">{data.excerpt}</Typography.Paragraph>
        {data.author && <Typography.Paragraph type="secondary">By {data.author.displayName}</Typography.Paragraph>}
        <TopicLinks topics={data.topics} style={{ marginTop: 8 }} />
        {data.coverUrl && (
          <img
            src={data.coverUrl}
            alt={data.coverAlt ?? ''}
            style={{ maxWidth: '100%', height: 'auto', marginTop: 16, display: 'block' }}
          />
        )}
      </header>
      <TableOfContents entries={toc} />
      <PostBody html={data.bodyHtml} toc={toc} youtubeId={data.youtubeId} />
      <RepoTagLink repoRef={data.repoRef} repoUrl={data.repoUrl} />
    </article>
  );
}
