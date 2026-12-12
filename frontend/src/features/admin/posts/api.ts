import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type {
  ApprovePostRequest,
  CreatePostRequest,
  EditPostRequest,
  PostImageQuery,
  PostImageView,
  PostPage,
  PostQuery,
  PostView,
  PreviewLink,
  RestorePostRevisionRequest,
  RevisionPage,
  RevisionQuery,
  RevisionView,
  SendBackPostRequest,
} from './types';

export const postsKeys = {
  all: ['admin', 'posts'] as const,
  lists: () => [...postsKeys.all, 'list'] as const,
  list: (query: PostQuery) => [...postsKeys.lists(), query] as const,
  detail: (id: string) => [...postsKeys.all, 'detail', id] as const,
  revisions: (id: string) => [...postsKeys.all, 'revisions', id] as const,
  revisionList: (id: string, query: RevisionQuery) => [...postsKeys.revisions(id), 'list', query] as const,
  revision: (id: string, number: number) => [...postsKeys.revisions(id), 'detail', number] as const,
  images: () => [...postsKeys.all, 'images'] as const,
  imageList: (query: PostImageQuery) => [...postsKeys.images(), query] as const,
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
    // A submit, a live edit, a send back and a restore each change the post's Revisions (CMS-03).
    return Promise.all([
      queryClient.invalidateQueries({ queryKey: postsKeys.lists() }),
      queryClient.invalidateQueries({ queryKey: postsKeys.revisions(saved.id) }),
    ]);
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

/** `GET /api/v1/posts/{id}/revisions` (`listPostRevisions`): one page of the post's Revisions, newest first. */
export function usePostRevisions(id: string, query: RevisionQuery) {
  return useQuery({
    queryKey: postsKeys.revisionList(id, query),
    queryFn: async (): Promise<RevisionPage> =>
      (await apiClient.get<RevisionPage>(`${base}/${id}/revisions`, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET /api/v1/posts/{id}/revisions/{number}` (`viewPostRevision`): the Revision's body and Review comment. */
export function usePostRevision(id: string, number: number | undefined) {
  return useQuery({
    queryKey: postsKeys.revision(id, number ?? 0),
    queryFn: async (): Promise<RevisionView> =>
      (await apiClient.get<RevisionView>(`${base}/${id}/revisions/${number}`)).data,
    enabled: number !== undefined,
  });
}

/**
 * `POST /api/v1/posts/{id}/revisions/{number}/restore` (`restorePostRevision`) with the post's loaded `version`: the
 * Revision becomes a new change of the post. Errors: `409 POST_NOT_EDITABLE`, `409 POST_VERSION_CONFLICT`, `404`.
 */
export function useRestorePostRevision(id: string) {
  const saved = useSaved();
  return useMutation({
    mutationFn: async ({ number, ...request }: RestorePostRevisionRequest & { number: number }): Promise<PostView> =>
      (await apiClient.post<PostView>(`${base}/${id}/revisions/${number}/restore`, request)).data,
    onSuccess: saved,
  });
}

/**
 * `GET /api/v1/posts/images` (`listRecentPostImages`, `POST_IMAGE_UPLOAD`): the caller's uploads and, with `postId`, the
 * post's images, newest first (the cover picker). Another Author's post answers `404`.
 */
export function useRecentPostImages(query: PostImageQuery, enabled = true) {
  return useQuery({
    queryKey: postsKeys.imageList(query),
    queryFn: async (): Promise<PostImageView[]> =>
      (await apiClient.get<PostImageView[]>(`${base}/images`, { params: query })).data,
    enabled,
  });
}

export interface PostImageUpload {
  file: File;
  alt?: string;
  /** 0 to 100 while the file is sent. */
  onProgress?: (percent: number) => void;
}

/**
 * `POST /api/v1/posts/images` (`uploadPostImage`, `POST_IMAGE_UPLOAD` with a second factor): multipart `file` (PNG or
 * JPEG, at most 10 MB) and an optional `alt`. Errors: `400 IMAGE_INVALID`, `413 IMAGE_TOO_LARGE`, `409 QUOTA_EXCEEDED`.
 */
export function useUploadPostImage() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ file, alt, onProgress }: PostImageUpload): Promise<PostImageView> => {
      const body = new FormData();
      body.append('file', file);
      if (alt) body.append('alt', alt);
      const response = await apiClient.post<PostImageView>(`${base}/images`, body, {
        onUploadProgress: (event) => {
          if (onProgress && event.total) onProgress(Math.round((event.loaded * 100) / event.total));
        },
      });
      return response.data;
    },
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: postsKeys.images() }),
  });
}

/**
 * `POST /api/v1/posts/{id}/preview-links` (`sharePostPreview`, CMS-15, `POST_WRITE`): a Preview link of the saved post,
 * valid 7 days, replacing the post's earlier links. It may write a `PREVIEW` Revision, so the Revisions are reloaded.
 * Errors: `404` (another Author's or an unknown post).
 */
export function useSharePostPreview(id: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<PreviewLink> =>
      (await apiClient.post<PreviewLink>(`${base}/${id}/preview-links`)).data,
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: postsKeys.revisions(id) }),
  });
}
