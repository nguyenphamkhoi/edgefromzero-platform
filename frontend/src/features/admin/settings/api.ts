import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { siteKeys } from '../../site/api';
import type { SiteSettingsResponse, UpdateSiteSettingsRequest } from './types';

export const settingsKeys = {
  all: ['admin', 'settings'] as const,
  list: () => [...settingsKeys.all, 'list'] as const,
};

const BASE = '/api/v1/admin/settings';

/** `GET /api/v1/admin/settings` (`readSettings`): every known key with its effective value; needs `SITE_SETTINGS`. */
export function useSiteSettings(enabled = true) {
  return useQuery({
    queryKey: settingsKeys.list(),
    queryFn: async (): Promise<SiteSettingsResponse> => (await apiClient.get<SiteSettingsResponse>(BASE)).data,
    enabled,
  });
}

/**
 * `PUT /api/v1/admin/settings` (`updateSettings`): 1 to 60 keys, `null` resets a key to its default. Answers every key
 * like the read. Errors: `400 SETTING_INVALID` (the rejected key in `errors[0].field`), `400 VALIDATION_FAILED`.
 * The public site data (banner, name, registration) is stale afterwards.
 */
export function useUpdateSiteSettings() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: UpdateSiteSettingsRequest): Promise<SiteSettingsResponse> =>
      (await apiClient.put<SiteSettingsResponse>(BASE, request)).data,
    onSuccess: (saved) => {
      queryClient.setQueryData(settingsKeys.list(), saved);
      return queryClient.invalidateQueries({ queryKey: siteKeys.all });
    },
  });
}
