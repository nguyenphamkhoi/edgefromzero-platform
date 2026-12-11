import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { ActiveFilter, CreateSetupRequest, Setup, SetupPage, UpdateSetupRequest } from './types';

export const setupsKeys = {
  all: ['journal', 'setups'] as const,
  list: (active: ActiveFilter, page: number, size: number) =>
    [...setupsKeys.all, 'list', { active, page, size }] as const,
  detail: (id: string) => [...setupsKeys.all, 'detail', id] as const,
};

const base = '/api/v1/journal/setups';

/** `GET /api/v1/journal/setups` (`listMySetups`), by name; needs `JOURNAL_USE`. */
export function useSetups(active: ActiveFilter, page: number, size: number) {
  return useQuery({
    queryKey: setupsKeys.list(active, page, size),
    queryFn: async (): Promise<SetupPage> =>
      (await apiClient.get<SetupPage>(base, { params: { active, page, size } })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET …/setups/{id}` (`getMySetup`). Errors: `404 SETUP_NOT_FOUND` (also for another member's Setup). */
export function useSetup(id: string | undefined) {
  return useQuery({
    queryKey: setupsKeys.detail(id ?? ''),
    queryFn: async (): Promise<Setup> => (await apiClient.get<Setup>(`${base}/${id ?? ''}`)).data,
    enabled: id !== undefined,
  });
}

function useChanged() {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: setupsKeys.all });
}

/** `POST …/setups` (`createSetup`), active. Errors: `400 VALIDATION_FAILED`, `409 SETUP_NAME_TAKEN`. */
export function useCreateSetup() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: CreateSetupRequest): Promise<Setup> =>
      (await apiClient.post<Setup>(base, request)).data,
    onSuccess: changed,
  });
}

/**
 * `PUT …/setups/{id}` (`updateSetup`) with every field, `active` and the loaded `version`; reordering rules is a PUT of
 * the new list. Errors: `404 SETUP_NOT_FOUND`, `409 SETUP_NAME_TAKEN`, `409 CONFLICT` (stale version).
 */
export function useUpdateSetup() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async ({ id, request }: { id: string; request: UpdateSetupRequest }): Promise<Setup> =>
      (await apiClient.put<Setup>(`${base}/${id}`, request)).data,
    onSuccess: changed,
  });
}

/** `DELETE …/setups/{id}` (`deleteSetup`). Errors: `404 SETUP_NOT_FOUND`, `409 SETUP_IN_USE`. */
export function useDeleteSetup() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (id: string): Promise<void> => {
      await apiClient.delete(`${base}/${id}`);
    },
    onSuccess: changed,
  });
}
