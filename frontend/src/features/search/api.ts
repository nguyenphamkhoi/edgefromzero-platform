import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { SearchScope, SiteSearchResult } from './types';

export const searchKeys = {
  all: ['search'] as const,
  results: (q: string, scope: SearchScope, page: number, size: number) =>
    [...searchKeys.all, q, scope, page, size] as const,
};

/**
 * `GET /api/v1/public/search` (`searchSite`, CMS-09): Published Posts and visible Threads that match `q`. `scope=all`
 * answers the best `size` of each section and ignores `page`; `posts` and `forum` page their one section from 0. No
 * request is sent while `enabled` is false (a query shorter than 2 characters).
 */
export function useSiteSearch(q: string, scope: SearchScope, page: number, size: number, enabled: boolean) {
  return useQuery({
    queryKey: searchKeys.results(q, scope, page, size),
    queryFn: async (): Promise<SiteSearchResult> =>
      (await apiClient.get<SiteSearchResult>('/api/v1/public/search', { params: { q, scope, page, size } })).data,
    enabled,
  });
}
