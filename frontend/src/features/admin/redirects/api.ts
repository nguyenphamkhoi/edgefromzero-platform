import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { blogKeys } from '../../blog/api';
import { postsKeys } from '../posts/api';
import type { PostView } from '../posts/types';
import type {
  ChangePostSlugRequest,
  CreateRedirectRequest,
  Redirect,
  RedirectPage,
  RedirectQuery,
  UpdateRedirectRequest,
} from './types';

export const redirectsKeys = {
  all: ['admin', 'redirects'] as const,
  lists: () => [...redirectsKeys.all, 'list'] as const,
  list: (query: RedirectQuery) => [...redirectsKeys.lists(), query] as const,
};

const base = '/api/v1/admin/redirects';

/** `GET /api/v1/admin/redirects` (`searchRedirects`): newest first, `q` in either path; needs `REDIRECT_MANAGE`. */
export function useRedirects(query: RedirectQuery) {
  return useQuery({
    queryKey: redirectsKeys.list(query),
    queryFn: async (): Promise<RedirectPage> => (await apiClient.get<RedirectPage>(base, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/** A Redirect change also changes what the public post pages answer. */
function useChanged() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: redirectsKeys.all }),
      queryClient.invalidateQueries({ queryKey: blogKeys.posts() }),
    ]);
}

/**
 * `POST …/redirects` (`createRedirect`). Errors: `400 VALIDATION_FAILED` (not a post path, or no post at the target),
 * `409 REDIRECT_EXISTS`, `409 REDIRECT_LOOP`, `409 REDIRECT_FROM_IN_USE`.
 */
export function useCreateRedirect() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: CreateRedirectRequest): Promise<Redirect> =>
      (await apiClient.post<Redirect>(base, request)).data,
    onSuccess: changed,
  });
}

/** `PUT …/redirects/{id}` (`updateRedirect`): a new target. Errors: `400`, `404`, `409 REDIRECT_LOOP`. */
export function useUpdateRedirect(id: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: UpdateRedirectRequest): Promise<Redirect> =>
      (await apiClient.put<Redirect>(`${base}/${id}`, request)).data,
    onSuccess: changed,
  });
}

/** `DELETE …/redirects/{id}` (`deleteRedirect`). Errors: `404`. */
export function useDeleteRedirect() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (id: string): Promise<void> => {
      await apiClient.delete(`${base}/${id}`);
    },
    onSuccess: changed,
  });
}

/**
 * `PUT /api/v1/admin/posts/{id}/slug` (`changePostSlug`) with the loaded `version`: the new address and a redirect from
 * the old one. Errors: `400`, `404`, `409 SLUG_NOT_FROZEN`, `SLUG_TAKEN`, `REDIRECT_LOOP`, `REDIRECT_EXISTS`,
 * `POST_VERSION_CONFLICT`.
 */
export function useChangePostSlug(id: string) {
  const queryClient = useQueryClient();
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: ChangePostSlugRequest): Promise<PostView> =>
      (await apiClient.put<PostView>(`/api/v1/admin/posts/${id}/slug`, request)).data,
    onSuccess: (saved) => {
      queryClient.setQueryData(postsKeys.detail(saved.id), saved);
      return Promise.all([changed(), queryClient.invalidateQueries({ queryKey: postsKeys.lists() })]);
    },
  });
}
