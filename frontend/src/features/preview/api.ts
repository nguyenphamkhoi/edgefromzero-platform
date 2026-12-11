import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { PostPreview, ReadPostPreviewRequest } from './types';

export const previewKeys = {
  all: ['preview'] as const,
  post: (token: string) => [...previewKeys.all, 'post', token] as const,
};

/**
 * `POST /api/v1/public/preview` (`readPostPreview`, CMS-15): the token travels in the body, never in a URL (ADR 0026).
 * Errors: `400 VALIDATION_FAILED` (not 43 characters), `404 PREVIEW_NOT_FOUND` (unknown, expired or replaced). The
 * answer is `no-store` on the server, so the client keeps it only while the page is open.
 */
export function usePostPreview(token: string) {
  return useQuery({
    queryKey: previewKeys.post(token),
    queryFn: async (): Promise<PostPreview> => {
      const request: ReadPostPreviewRequest = { token };
      return (await apiClient.post<PostPreview>('/api/v1/public/preview', request)).data;
    },
    enabled: token !== '',
    gcTime: 0,
  });
}
