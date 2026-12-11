import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { mistakesKeys } from '../mistakes/api';
import { tradesKeys } from '../trades/api';
import type { LessonPost, PublicPost, SaveTradeReviewRequest, SiteSearchResult, TradeReview } from './types';

export const reviewKeys = {
  all: ['journal', 'reviews'] as const,
  detail: (tradeId: string) => [...reviewKeys.all, tradeId] as const,
  posts: (q: string) => [...reviewKeys.all, 'lesson-posts', q] as const,
  post: (slug: string) => [...reviewKeys.all, 'lesson-post', slug] as const,
};

const url = (tradeId: string) => `/api/v1/journal/trades/${tradeId}/review`;

/** How many posts the lesson picker shows for a search. */
export const LESSON_SEARCH_SIZE = 8;

/** `GET …/trades/{id}/review` (`getTradeReview`). Errors: `404 TRADE_NOT_FOUND`. */
export function useTradeReview(tradeId: string) {
  return useQuery({
    queryKey: reviewKeys.detail(tradeId),
    queryFn: async (): Promise<TradeReview> => (await apiClient.get<TradeReview>(url(tradeId))).data,
  });
}

/**
 * `PUT …/trades/{id}/review` (`saveTradeReview`): the whole Review with the Trade's Mistakes. The Trade lists ("to
 * review") and the Mistakes (trade counts) are read again. Errors: `400 VALIDATION_FAILED`, `404 TRADE_NOT_FOUND`,
 * `MISTAKE_NOT_FOUND`, `LESSON_POST_NOT_FOUND`, `409 TRADE_NOT_CLOSED`, `MISTAKE_RETIRED`.
 */
export function useSaveTradeReview(tradeId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: SaveTradeReviewRequest): Promise<TradeReview> =>
      (await apiClient.put<TradeReview>(url(tradeId), request)).data,
    onSuccess: (review) => {
      queryClient.setQueryData(reviewKeys.detail(tradeId), review);
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: [...tradesKeys.all, 'list'] }),
        queryClient.invalidateQueries({ queryKey: mistakesKeys.all }),
      ]);
    },
  });
}

/**
 * The lesson picker's search: `GET /api/v1/public/search` (`searchSite`, `scope=posts`), Published Posts only. No
 * request while `q` is shorter than 2 characters.
 */
export function useLessonPostSearch(q: string) {
  return useQuery({
    queryKey: reviewKeys.posts(q),
    queryFn: async (): Promise<SiteSearchResult> =>
      (
        await apiClient.get<SiteSearchResult>('/api/v1/public/search', {
          params: { q, scope: 'posts', page: 0, size: LESSON_SEARCH_SIZE },
        })
      ).data,
    enabled: q.trim().length >= 2,
  });
}

/**
 * A search hit carries no id, so the chosen Post is read by its slug (`viewPublicPost`) for the id the Review stores.
 * Errors: `404 NOT_FOUND` when it is no longer published.
 */
export function useFindLessonPost() {
  const queryClient = useQueryClient();
  return (slug: string): Promise<LessonPost> =>
    queryClient.fetchQuery({
      queryKey: reviewKeys.post(slug),
      queryFn: async (): Promise<LessonPost> => {
        const post = (await apiClient.get<PublicPost>(`/api/v1/public/posts/${encodeURIComponent(slug)}`)).data;
        return { id: post.id, slug: post.slug, title: post.title };
      },
    });
}
