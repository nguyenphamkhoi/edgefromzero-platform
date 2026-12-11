import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { ForumCategory } from './types';

export const forumKeys = {
  all: ['forum'] as const,
  categories: () => [...forumKeys.all, 'categories'] as const,
};

/** `GET /api/v1/public/forum/categories` (`listPublicCategories`): every Category by position, then name. */
export function useForumCategories() {
  return useQuery({
    queryKey: forumKeys.categories(),
    queryFn: async (): Promise<ForumCategory[]> =>
      (await apiClient.get<ForumCategory[]>('/api/v1/public/forum/categories')).data,
  });
}
