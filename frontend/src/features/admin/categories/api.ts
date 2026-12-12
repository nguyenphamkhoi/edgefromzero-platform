import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { forumKeys } from '../../forum/api';
import type { AdminCategory, CreateCategoryRequest, UpdateCategoryRequest } from './types';

export const categoriesKeys = {
  all: ['admin', 'forum', 'categories'] as const,
  list: () => [...categoriesKeys.all, 'list'] as const,
};

const base = '/api/v1/admin/forum/categories';

/** `GET /api/v1/admin/forum/categories` (`listAdminCategories`): needs `CATEGORY_MANAGE`. */
export function useAdminCategories() {
  return useQuery({
    queryKey: categoriesKeys.list(),
    queryFn: async (): Promise<AdminCategory[]> => (await apiClient.get<AdminCategory[]>(base)).data,
  });
}

/** After a change both the admin list and the public `/forum` list are stale. */
function useChanged() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: categoriesKeys.all }),
      queryClient.invalidateQueries({ queryKey: forumKeys.categories() }),
    ]);
}

/** `POST …/categories` (`createCategory`). Errors: `400 VALIDATION_FAILED`, `409 CATEGORY_SLUG_TAKEN`. */
export function useCreateCategory() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: CreateCategoryRequest): Promise<AdminCategory> =>
      (await apiClient.post<AdminCategory>(base, request)).data,
    onSuccess: changed,
  });
}

/**
 * `PUT …/categories/{id}` (`updateCategory`) with the loaded `version`. Errors: `404 CATEGORY_NOT_FOUND`,
 * `409 CATEGORY_SYSTEM_PROTECTED`, `409 CONFLICT` (stale version).
 */
export function useUpdateCategory(id: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: UpdateCategoryRequest): Promise<AdminCategory> =>
      (await apiClient.put<AdminCategory>(`${base}/${id}`, request)).data,
    onSuccess: changed,
  });
}

/** `DELETE …/categories/{id}` (`deleteCategory`). Errors: `409 CATEGORY_SYSTEM_PROTECTED`, `409 CATEGORY_NOT_EMPTY`. */
export function useDeleteCategory() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (id: string): Promise<void> => {
      await apiClient.delete(`${base}/${id}`);
    },
    onSuccess: changed,
  });
}
