import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { UpdateWeeklyReviewRequest, WeeklyReview, WeeklyReviewPage } from './types';

export const weeklyReviewsKeys = {
  all: ['journal', 'weekly-reviews'] as const,
  list: (page: number, size: number) => [...weeklyReviewsKeys.all, 'list', { page, size }] as const,
  detail: (isoWeek: string) => [...weeklyReviewsKeys.all, 'detail', isoWeek] as const,
};

const base = '/api/v1/journal/weekly-reviews';

/** `GET /api/v1/journal/weekly-reviews` (`listMyWeeklyReviews`), newest week first; needs `JOURNAL_USE`. */
export function useWeeklyReviews(page: number, size: number) {
  return useQuery({
    queryKey: weeklyReviewsKeys.list(page, size),
    queryFn: async (): Promise<WeeklyReviewPage> =>
      (await apiClient.get<WeeklyReviewPage>(base, { params: { page, size } })).data,
    placeholderData: keepPreviousData,
  });
}

/**
 * `GET …/weekly-reviews/{isoWeek}` (`getMyWeeklyReview`). Errors: `400 VALIDATION_FAILED` (not a week such as
 * `2026-W50`), `404 WEEKLY_REVIEW_NOT_FOUND` (also for another member's review).
 */
export function useWeeklyReview(isoWeek: string | undefined) {
  return useQuery({
    queryKey: weeklyReviewsKeys.detail(isoWeek ?? ''),
    queryFn: async (): Promise<WeeklyReview> =>
      (await apiClient.get<WeeklyReview>(`${base}/${encodeURIComponent(isoWeek ?? '')}`)).data,
    enabled: isoWeek !== undefined,
  });
}

function useChanged() {
  const queryClient = useQueryClient();
  return (review: WeeklyReview) => {
    queryClient.setQueryData(weeklyReviewsKeys.detail(review.isoWeek), review);
    return queryClient.invalidateQueries({ queryKey: weeklyReviewsKeys.all });
  };
}

/**
 * `POST …/weekly-reviews` (`createWeeklyReview`): the review of an ended week, created by hand (no reminder). Errors:
 * `400 VALIDATION_FAILED` (a malformed week or one not ended in the profile's time zone), `409 WEEKLY_REVIEW_EXISTS`.
 */
export function useCreateWeeklyReview() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (isoWeek: string): Promise<WeeklyReview> =>
      (await apiClient.post<WeeklyReview>(base, { isoWeek })).data,
    onSuccess: changed,
  });
}

/**
 * `PUT …/weekly-reviews/{isoWeek}` (`updateWeeklyReview`): notes, focus and completion with the loaded `version`.
 * Errors: `400 VALIDATION_FAILED`, `404 WEEKLY_REVIEW_NOT_FOUND`, `409 CONFLICT` (stale version).
 */
export function useUpdateWeeklyReview() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async ({
      isoWeek,
      request,
    }: {
      isoWeek: string;
      request: UpdateWeeklyReviewRequest;
    }): Promise<WeeklyReview> =>
      (await apiClient.put<WeeklyReview>(`${base}/${encodeURIComponent(isoWeek)}`, request)).data,
    onSuccess: changed,
  });
}

/**
 * `POST …/weekly-reviews/{isoWeek}/recompute` (`recomputeWeeklyReview`): takes the week's figures again while the
 * review is open. Errors: `404 WEEKLY_REVIEW_NOT_FOUND`, `409 WEEKLY_REVIEW_COMPLETED`, `409 CONFLICT`.
 */
export function useRecomputeWeeklyReview() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async ({ isoWeek, version }: { isoWeek: string; version: number }): Promise<WeeklyReview> =>
      (await apiClient.post<WeeklyReview>(`${base}/${encodeURIComponent(isoWeek)}/recompute`, { version })).data,
    onSuccess: changed,
  });
}
