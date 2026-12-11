import { useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { forumKeys } from '../../forum/api';
import type { AdminTag, TagNameRequest } from './types';

const base = '/api/v1/admin/forum/tags';

/** After a change the Tag list and the thread lists (their chips) are stale. */
function useChanged() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: forumKeys.tags() }),
      queryClient.invalidateQueries({ queryKey: forumKeys.threads() }),
    ]);
}

/** `POST /api/v1/admin/forum/tags` (`createTag`). Errors: `400 VALIDATION_FAILED`, `409 TAG_SLUG_TAKEN`. */
export function useCreateTag() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: TagNameRequest): Promise<AdminTag> =>
      (await apiClient.post<AdminTag>(base, request)).data,
    onSuccess: changed,
  });
}

/**
 * `PUT …/tags/{id}` (`renameTag`): the slug stays. Errors: `400 VALIDATION_FAILED`, `404 TAG_NOT_FOUND`,
 * `409 TAG_SLUG_TAKEN`.
 */
export function useRenameTag(id: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: TagNameRequest): Promise<AdminTag> =>
      (await apiClient.put<AdminTag>(`${base}/${id}`, request)).data,
    onSuccess: changed,
  });
}

/** `DELETE …/tags/{id}` (`deleteTag`): the Tag leaves every thread. Errors: `404 TAG_NOT_FOUND`. */
export function useDeleteTag() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (id: string): Promise<void> => {
      await apiClient.delete(`${base}/${id}`);
    },
    onSuccess: changed,
  });
}
