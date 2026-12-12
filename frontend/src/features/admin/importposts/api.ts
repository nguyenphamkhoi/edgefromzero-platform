import { useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { blogKeys } from '../../blog/api';
import { postsKeys } from '../posts/api';
import { seriesKeys } from '../series/api';
import type { ImportPostRequest, ImportSeriesRequest, PostImportResult, SeriesImportResult } from './types';

/** The import has no query of its own; the mutations carry these keys. */
export const importPostsKeys = {
  all: ['admin', 'import', 'posts'] as const,
};

const base = '/api/v1/admin/content/import';

/** Called once after a real import, not per post: refreshes the post, Series and public lists. */
export function useImportFinished() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: postsKeys.all }),
      queryClient.invalidateQueries({ queryKey: seriesKeys.all }),
      queryClient.invalidateQueries({ queryKey: blogKeys.all }),
    ]);
}

/** `POST …/import/series` (`importOldSiteSeries`): every Series of the bundle at once; needs `POST_PUBLISH`. */
export function useImportSeries() {
  return useMutation({
    mutationKey: [...importPostsKeys.all, 'series'],
    mutationFn: async (request: ImportSeriesRequest): Promise<SeriesImportResult> =>
      (await apiClient.post<SeriesImportResult>(`${base}/series`, request)).data,
  });
}

export interface ImportPostVariables {
  post: ImportPostRequest;
  dryRun: boolean;
  /** The post's image files, sent only on a real import; each part's filename is the bundle's image name. */
  images: File[];
}

/**
 * `POST …/import/posts` (`importOldSitePost`, multipart): one post. A refusal is a `200` with `REFUSED`; errors are
 * `400 VALIDATION_FAILED`, `409 POST_VERSION_CONFLICT`, `409 SLUG_TAKEN` and `413` (the post with its images is too large).
 */
export function useImportPost() {
  return useMutation({
    mutationKey: [...importPostsKeys.all, 'post'],
    mutationFn: async ({ post, dryRun, images }: ImportPostVariables): Promise<PostImportResult> => {
      const body = new FormData();
      body.append('post', new Blob([JSON.stringify(post)], { type: 'application/json' }));
      for (const image of images) body.append('images', image, image.name);
      return (await apiClient.post<PostImportResult>(`${base}/posts`, body, { params: { dryRun } })).data;
    },
  });
}
