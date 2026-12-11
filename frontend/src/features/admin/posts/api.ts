import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type {
  ApprovePostRequest,
  CreatePostRequest,
  EditPostRequest,
  PostPage,
  PostQuery,
  PostView,
  SendBackPostRequest,
} from './types';

export const postsKeys = {
  all: ['admin', 'posts'] as const,
  lists: () => [...postsKeys.all, 'list'] as const,
  list: (query: PostQuery) => [...postsKeys.lists(), query] as const,
  detail: (id: string) => [...postsKeys.all, 'detail', id] as const,
};

const base = '/api/v1/posts';

/** `GET /api/v1/posts` (`searchStaffPosts`): one page of posts, newest change first; `scope=all` needs `POST_PUBLISH`. */
export function useStaffPosts(query: PostQuery) {
  return useQuery({
    queryKey: postsKeys.list(query),
    queryFn: async (): Promise<PostPage> => (await apiClient.get<PostPage>(base, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET /api/v1/posts/{id}` (`findPost`): another Author's post answers `404`. */
export function usePost(id: string | undefined) {
  return useQuery({
    queryKey: postsKeys.detail(id ?? ''),
    queryFn: async (): Promise<PostView> => (await apiClient.get<PostView>(`${base}/${id}`)).data,
    enabled: id !== undefined,
  });
}

function useSaved() {
  const queryClient = useQueryClient();
  return (saved: PostView) => {
    queryClient.setQueryData(postsKeys.detail(saved.id), saved);
    return queryClient.invalidateQueries({ queryKey: postsKeys.lists() });
  };
}

/** `POST /api/v1/posts` (`createPost`): a new Draft owned by the caller. Errors: `400`, `409 SLUG_TAKEN`. */
export function useCreatePost() {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (request: CreatePostRequest): Promise<PostView> =>
      (await apiClient.post<PostView>(base, request)).data,
    onSuccess: saved,
  });
}

/**
 * `PUT /api/v1/posts/{id}` (`editPost`) with the loaded `version`. Errors: `409 POST_VERSION_CONFLICT`, `409 SLUG_TAKEN`,
 * `409 POST_NOT_EDITABLE` (In review or Scheduled).
 */
export function useEditPost(id: string) {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (request: EditPostRequest): Promise<PostView> =>
      (await apiClient.put<PostView>(`${base}/${id}`, request)).data,
    onSuccess: saved,
  });
}

/** `POST /api/v1/posts/{id}/submit` (`submitPost`, `POST_SUBMIT`). Errors: `400` (no body), `409 POST_TRANSITION_INVALID`. */
export function useSubmitPost(id: string) {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (): Promise<PostView> => (await apiClient.post<PostView>(`${base}/${id}/submit`)).data,
    onSuccess: saved,
  });
}

/**
 * `POST /api/v1/posts/{id}/approve` (`approvePost`, `POST_PUBLISH`): now without `publishAt`, else scheduled (UTC).
 * Errors: `400` (`publishAt` not in the future), `409 POST_TRANSITION_INVALID`, `409 POST_VERSION_CONFLICT`.
 */
export function useApprovePost(id: string) {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (request: ApprovePostRequest): Promise<PostView> =>
      (await apiClient.post<PostView>(`${base}/${id}/approve`, request)).data,
    onSuccess: saved,
  });
}

/** `POST /api/v1/posts/{id}/send-back` (`sendBackPost`, `POST_PUBLISH`) with the Review comment. */
export function useSendBackPost(id: string) {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (request: SendBackPostRequest): Promise<PostView> =>
      (await apiClient.post<PostView>(`${base}/${id}/send-back`, request)).data,
    onSuccess: saved,
  });
}

/** `POST /api/v1/posts/{id}/unpublish` (`unpublishPost`, `POST_PUBLISH`). Errors: `409 POST_TRANSITION_INVALID`. */
export function useUnpublishPost(id: string) {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (): Promise<PostView> => (await apiClient.post<PostView>(`${base}/${id}/unpublish`)).data,
    onSuccess: saved,
  });
}
