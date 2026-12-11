import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { PublicSitePage, SitePageSlug } from './types';

/** The server lets a Site page be cached for 60 s (`Cache-Control: public, max-age=60`); the client keeps it as long. */
const SITE_PAGE_STALE_MS = 60_000;

export const blogKeys = {
  all: ['blog'] as const,
  sitePage: (slug: SitePageSlug) => [...blogKeys.all, 'site-page', slug] as const,
};

/** `GET /api/v1/public/pages/{slug}` (`readSitePage`, CMS-18): public; any slug but the three is `404`. */
export function useSitePage(slug: SitePageSlug) {
  return useQuery({
    queryKey: blogKeys.sitePage(slug),
    queryFn: async (): Promise<PublicSitePage> =>
      (await apiClient.get<PublicSitePage>(`/api/v1/public/pages/${slug}`)).data,
    staleTime: SITE_PAGE_STALE_MS,
  });
}
