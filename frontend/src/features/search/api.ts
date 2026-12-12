import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { ForumSearchFilters, SearchScope, SiteSearchResult } from './types';

export const searchKeys = {
  all: ['search'] as const,
  results: (q: string, scope: SearchScope, page: number, size: number, filters: ForumSearchFilters) =>
    [...searchKeys.all, q, scope, page, size, filters] as const,
};

/** The forum filters that are set, for every scope but `posts` (which refuses them). */
function forumParams(scope: SearchScope, filters: ForumSearchFilters): ForumSearchFilters {
  if (scope === 'posts') return {};
  return {
    ...(filters.category ? { category: filters.category } : {}),
    ...(filters.tag ? { tag: filters.tag } : {}),
    ...(filters.solved ? { solved: filters.solved } : {}),
  };
}

/**
 * `GET /api/v1/public/search` (`searchSite`, CMS-09): Published Posts and visible Threads that match `q`. `scope=all`
 * answers the best `size` of each section and ignores `page`; `posts` and `forum` page their one section from 0. No
 * request is sent while `enabled` is false (a query shorter than 2 characters). The forum filters (FRM-11) narrow the
 * forum section; an unknown Category or Tag slug answers an empty section.
 */
export function useSiteSearch(
  q: string,
  scope: SearchScope,
  page: number,
  size: number,
  enabled: boolean,
  filters: ForumSearchFilters = {},
) {
  const forum = forumParams(scope, filters);
  return useQuery({
    queryKey: searchKeys.results(q, scope, page, size, forum),
    queryFn: async (): Promise<SiteSearchResult> =>
      (
        await apiClient.get<SiteSearchResult>('/api/v1/public/search', {
          params: { q, scope, page, size, ...forum },
        })
      ).data,
    enabled,
  });
}
