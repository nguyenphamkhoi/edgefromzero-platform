import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { Checklist } from './types';

export const checklistKeys = {
  all: ['journal', 'checklist'] as const,
  forSetup: (setupId: string) => [...checklistKeys.all, { setupId }] as const,
};

/**
 * `GET /api/v1/journal/checklist?setupId` (`getMyChecklist`): the Setup's Rules, then the "avoid" items; without a Setup
 * (`''`) only the latter. Errors: `404 SETUP_NOT_FOUND` (also for another member's Setup).
 */
export function useChecklist(setupId: string) {
  return useQuery({
    queryKey: checklistKeys.forSetup(setupId),
    queryFn: async (): Promise<Checklist> =>
      (
        await apiClient.get<Checklist>('/api/v1/journal/checklist', {
          params: setupId === '' ? {} : { setupId },
        })
      ).data,
  });
}
