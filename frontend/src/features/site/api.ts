import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { PublicSite } from './types';

/** The server caches the answer for 60 s (`Cache-Control: public, max-age=60`); the client keeps it as long. */
export const SITE_STALE_MS = 60_000;

export const siteKeys = {
  all: ['site'] as const,
  info: () => [...siteKeys.all, 'info'] as const,
};

/**
 * `GET /api/v1/public/site` (`readPublicSite`, ADM-05): the site name, the Announcement banner, whether registration is
 * open and the beta flags. Public; every page of the public layout reads it from the cache.
 */
export function useSiteInfo() {
  return useQuery({
    queryKey: siteKeys.info(),
    queryFn: async (): Promise<PublicSite> => (await apiClient.get<PublicSite>('/api/v1/public/site')).data,
    staleTime: SITE_STALE_MS,
  });
}
