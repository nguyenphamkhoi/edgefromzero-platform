import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { CreateSeriesRequest, EditSeriesRequest, SeriesDetail, SeriesListPage } from './types';

export const seriesKeys = {
  all: ['admin', 'series'] as const,
  lists: () => [...seriesKeys.all, 'list'] as const,
  list: (page: number, size: number) => [...seriesKeys.lists(), page, size] as const,
  details: () => [...seriesKeys.all, 'detail'] as const,
  detail: (id: string) => [...seriesKeys.details(), id] as const,
};

const base = '/api/v1/series';

/** `GET /api/v1/series` (`listSeries`): needs `POST_WRITE`; ordered by title, `page` from 0, `size` 1–100. */
export function useSeriesList(page: number, size: number) {
  return useQuery({
    queryKey: seriesKeys.list(page, size),
    queryFn: async (): Promise<SeriesListPage> =>
      (await apiClient.get<SeriesListPage>(base, { params: { page, size } })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET /api/v1/series/{id}` (`viewSeries`): every Lesson, Drafts included. `404` for an unknown Series. */
export function useSeriesDetail(id: string) {
  return useQuery({
    queryKey: seriesKeys.detail(id),
    queryFn: async (): Promise<SeriesDetail> => (await apiClient.get<SeriesDetail>(`${base}/${id}`)).data,
  });
}

/** A change of one Series can change another (a move) and every list's lesson count. */
function useChanged() {
  const queryClient = useQueryClient();
  return (saved?: SeriesDetail) => {
    if (saved) queryClient.setQueryData(seriesKeys.detail(saved.id), saved);
    return queryClient.invalidateQueries({ queryKey: seriesKeys.all });
  };
}

/** `POST /api/v1/series` (`createSeries`). Errors: `400 VALIDATION_FAILED`, `409 SERIES_SLUG_TAKEN`. */
export function useCreateSeries() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: CreateSeriesRequest): Promise<SeriesDetail> =>
      (await apiClient.post<SeriesDetail>(base, request)).data,
    onSuccess: changed,
  });
}

/** `PUT /api/v1/series/{id}` (`editSeries`): title, description and status; the slug never changes. */
export function useEditSeries(id: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: EditSeriesRequest): Promise<SeriesDetail> =>
      (await apiClient.put<SeriesDetail>(`${base}/${id}`, request)).data,
    onSuccess: changed,
  });
}

/** `DELETE /api/v1/series/{id}` (`deleteSeries`). Errors: `409 SERIES_NOT_EMPTY`. */
export function useDeleteSeries() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (id: string): Promise<void> => {
      await apiClient.delete(`${base}/${id}`);
    },
    onSuccess: (_, id) => {
      queryClient.removeQueries({ queryKey: seriesKeys.detail(id) });
      return queryClient.invalidateQueries({ queryKey: seriesKeys.lists() });
    },
  });
}

export interface PlaceLesson {
  seriesId: string;
  postId: string;
  /** From 1; a position above the count puts the post last. */
  position: number;
}

/**
 * `PUT /api/v1/series/{id}/lessons/{postId}` (`placeLesson`): adds the post, reorders it, or moves it from another
 * Series. Errors: `404` (series or post), `409 POST_IN_OTHER_SERIES`.
 */
export function usePlaceLesson() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async ({ seriesId, postId, position }: PlaceLesson): Promise<SeriesDetail> =>
      (await apiClient.put<SeriesDetail>(`${base}/${seriesId}/lessons/${postId}`, { position })).data,
    onSuccess: changed,
  });
}

/** `DELETE /api/v1/series/{id}/lessons/{postId}` (`removeLesson`): the later Lessons close the gap. */
export function useRemoveLesson(seriesId: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (postId: string): Promise<void> => {
      await apiClient.delete(`${base}/${seriesId}/lessons/${postId}`);
    },
    onSuccess: () => changed(),
  });
}
