import { Alert, Typography } from 'antd';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { RichTextView } from '../../../shared/richtext/RichTextView';
import { useSitePage } from '../api';
import { SITE_PAGES, type SitePageSlug } from '../types';
import { NotFoundPage } from './NotFoundPage';

/** `/about/`, `/privacy/`, `/terms/` (CMS-18): an Administrator's text, live as soon as it is saved. */
export function SitePage({ slug }: { slug: SitePageSlug }) {
  const page = useSitePage(slug);
  const fallbackTitle = SITE_PAGES.find((p) => p.slug === slug)?.title ?? '';
  usePageTitle(page.data?.title ?? fallbackTitle);

  if (page.isPending) return <PageSpinner />;
  if (page.isError) {
    if (page.error instanceof ApiError && page.error.status === 404) return <NotFoundPage />;
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={page.error instanceof ApiError ? page.error.message : errorMessage(undefined)}
      />
    );
  }
  return (
    <article style={{ maxWidth: 760, margin: '0 auto' }}>
      <Typography.Title level={1}>{page.data.title}</Typography.Title>
      <RichTextView html={page.data.bodyHtml} />
    </article>
  );
}
