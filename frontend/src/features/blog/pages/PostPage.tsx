import { Alert, Divider, Typography } from 'antd';
import { useMemo } from 'react';
import { useParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { SubscribeForm } from '../../newsletter/components/SubscribeForm';
import { usePublicPost } from '../api';
import { DiscussionPanel } from '../components/DiscussionPanel';
import { PostBody } from '../components/PostBody';
import { ReadMarker } from '../components/ReadMarker';
import { ReadingMeta } from '../components/ReadingMeta';
import { RepoTagLink } from '../components/RepoTagLink';
import { SeriesNav } from '../components/SeriesNav';
import { TableOfContents } from '../components/TableOfContents';
import { TopicLinks } from '../components/TopicLinks';
import { buildToc } from '../headings';
import { useCanonicalSlug } from '../useCanonicalSlug';
import { useViewPing } from '../useViewPing';
import { NotFoundPage } from './NotFoundPage';

/**
 * `/posts/<slug>/` (CMS-12): a Published Post with its reading aids, the newsletter form under it and the slots
 * `series` (CMS-04), `discussion` (CMS-08), the view ping (CMS-13) and the read marker after the body (CMS-14). An
 * unknown or unpublished Slug is the not-found page. No source credit is ever shown.
 */
export function PostPage() {
  const { slug = '' } = useParams();
  const post = usePublicPost(slug);
  usePageTitle(post.data?.displayTitle ?? 'Post');
  useViewPing(post.data?.slug);
  useCanonicalSlug(slug, post.data);
  const toc = useMemo(() => (post.data ? buildToc(post.data.bodyHtml) : []), [post.data]);

  if (post.isPending) return <PageSpinner />;
  if (post.isError) {
    if (post.error instanceof ApiError && post.error.status === 404) return <NotFoundPage />;
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={post.error instanceof ApiError ? post.error.message : errorMessage(undefined)}
      />
    );
  }
  const data = post.data;
  return (
    <article style={{ maxWidth: 760, margin: '0 auto' }}>
      <header>
        <Typography.Title level={1} style={{ marginBottom: 8 }}>
          {data.displayTitle}
        </Typography.Title>
        {data.kind === 'gotcha' && data.displayTitle !== data.title && (
          <Typography.Paragraph type="secondary">{data.title}</Typography.Paragraph>
        )}
        <ReadingMeta publishedAt={data.publishedAt} updatedAt={data.updatedAt} readingMinutes={data.readingMinutes} />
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
      <SeriesNav post={data} />
      <TableOfContents entries={toc} />
      <PostBody html={data.bodyHtml} toc={toc} youtubeId={data.youtubeId} />
      <ReadMarker key={data.id} post={data} />
      <RepoTagLink repoRef={data.repoRef} repoUrl={data.repoUrl} />
      <Divider />
      <section aria-labelledby="post-subscribe">
        <Typography.Title level={2} id="post-subscribe" style={{ fontSize: 20 }}>
          Get the next post by email
        </Typography.Title>
        <SubscribeForm />
      </section>
      <DiscussionPanel post={data} />
    </article>
  );
}
