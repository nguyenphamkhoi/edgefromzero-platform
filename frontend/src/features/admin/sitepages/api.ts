import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { blogKeys } from '../../blog/api';
import type { SaveSitePageRequest, SitePageListItem, SitePageView } from './types';

export const sitePagesKeys = {
  all: ['admin', 'site-pages'] as const,
  list: () => [...sitePagesKeys.all, 'list'] as const,
  detail: (slug: string) => [...sitePagesKeys.all, 'detail', slug] as const,
};

const base = '/api/v1/admin/pages';

/** `GET /api/v1/admin/pages` (`listSitePages`, `SITE_SETTINGS`): the three Site pages and their last edit. */
export function useSitePages() {
  return useQuery({
    queryKey: sitePagesKeys.list(),
    queryFn: async (): Promise<SitePageListItem[]> => (await apiClient.get<SitePageListItem[]>(base)).data,
  });
}

/** `GET /api/v1/admin/pages/{slug}` (`findSitePageForEdit`): any slug but the three is `404`. */
export function useSitePageForEdit(slug: string) {
  return useQuery({
    queryKey: sitePagesKeys.detail(slug),
    queryFn: async (): Promise<SitePageView> => (await apiClient.get<SitePageView>(`${base}/${slug}`)).data,
  });
}

/**
 * `PUT /api/v1/admin/pages/{slug}` (`saveSitePage`) with the loaded `version`; live at once. Errors: `400
 * VALIDATION_FAILED`, `409 PAGE_VERSION_CONFLICT`.
 */
export function useSaveSitePage(slug: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: SaveSitePageRequest): Promise<SitePageView> =>
      (await apiClient.put<SitePageView>(`${base}/${slug}`, request)).data,
    onSuccess: (saved) => {
      queryClient.setQueryData(sitePagesKeys.detail(slug), saved);
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: sitePagesKeys.list() }),
        // The public page in this tab shows the new text at once.
        queryClient.invalidateQueries({ queryKey: [...blogKeys.all, 'site-page', slug] }),
      ]);
    },
  });
}
