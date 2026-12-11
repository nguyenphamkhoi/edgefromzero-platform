import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { JournalSettings, SaveJournalSettingsRequest } from './types';

export const journalSettingsKeys = {
  all: ['journal', 'settings'] as const,
};

const base = '/api/v1/journal/settings';

/** `GET /api/v1/journal/settings` (`getJournalSettings`): the defaults until the member saves their own. */
export function useJournalSettings() {
  return useQuery({
    queryKey: journalSettingsKeys.all,
    queryFn: async (): Promise<JournalSettings> => (await apiClient.get<JournalSettings>(base)).data,
  });
}

/** `PUT /api/v1/journal/settings` (`saveJournalSettings`): every setting. Errors: `400 VALIDATION_FAILED`. */
export function useSaveJournalSettings() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: SaveJournalSettingsRequest): Promise<JournalSettings> =>
      (await apiClient.put<JournalSettings>(base, request)).data,
    onSuccess: (settings) => queryClient.setQueryData(journalSettingsKeys.all, settings),
  });
}
