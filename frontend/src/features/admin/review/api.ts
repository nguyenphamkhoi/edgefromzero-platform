import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { ReviewItemView, ReviewQueuePage, ReviewQueueQuery } from './types';

export const reviewKeys = {
  all: ['admin', 'review'] as const,
  lists: () => [...reviewKeys.all, 'list'] as const,
  list: (query: ReviewQueueQuery) => [...reviewKeys.lists(), query] as const,
  item: (postId: string) => [...reviewKeys.all, 'item', postId] as const,
};

const base = '/api/v1/admin/review-queue';

/** `GET /api/v1/admin/review-queue` (`listReviewQueue`, `POST_PUBLISH`): the posts in review, oldest submission first. */
export function useReviewQueue(query: ReviewQueueQuery) {
  return useQuery({
    queryKey: reviewKeys.list(query),
    queryFn: async (): Promise<ReviewQueuePage> => (await apiClient.get<ReviewQueuePage>(base, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/**
 * `GET /api/v1/admin/review-queue/{postId}` (`viewReviewItem`, `POST_PUBLISH`): the post with its last published
 * Revision (`base`, null when it never was published). A post no longer in review answers `404`.
 */
export function useReviewItem(postId: string) {
  return useQuery({
    queryKey: reviewKeys.item(postId),
    queryFn: async (): Promise<ReviewItemView> => (await apiClient.get<ReviewItemView>(`${base}/${postId}`)).data,
  });
}
