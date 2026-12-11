import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type {
  AcceptAnswerRequest,
  EditReplyRequest,
  EditThreadRequest,
  ForumCategory,
  PostReplyRequest,
  ReplyPage,
  ReplyView,
  StartedThread,
  StartThreadRequest,
  ThreadPage,
  ThreadSort,
  ThreadView,
} from './types';
import { REPLIES_PAGE_SIZE, THREADS_PAGE_SIZE } from './types';

export interface ThreadListParams {
  category: string;
  sort: ThreadSort;
  /** From 0. */
  page: number;
}

export const forumKeys = {
  all: ['forum'] as const,
  categories: () => [...forumKeys.all, 'categories'] as const,
  threads: () => [...forumKeys.all, 'threads'] as const,
  threadList: (params: ThreadListParams) => [...forumKeys.threads(), 'list', params] as const,
  thread: (number: number) => [...forumKeys.threads(), 'detail', number] as const,
  replies: (number: number) => [...forumKeys.thread(number), 'replies'] as const,
  replyPage: (number: number, page: number) => [...forumKeys.replies(number), page] as const,
};

const PUBLIC_THREADS = '/api/v1/public/forum/threads';
const MEMBER_THREADS = '/api/v1/forum/threads';

/** `GET /api/v1/public/forum/categories` (`listPublicCategories`): every Category by position, then name. */
export function useForumCategories() {
  return useQuery({
    queryKey: forumKeys.categories(),
    queryFn: async (): Promise<ForumCategory[]> =>
      (await apiClient.get<ForumCategory[]>('/api/v1/public/forum/categories')).data,
  });
}

/**
 * `GET /api/v1/public/forum/threads` (`listThreads`): one Category's visible threads, newest activity first, 20 a page.
 * Errors: `404 CATEGORY_NOT_FOUND`.
 */
export function useThreads(params: ThreadListParams) {
  return useQuery({
    queryKey: forumKeys.threadList(params),
    queryFn: async (): Promise<ThreadPage> =>
      (
        await apiClient.get<ThreadPage>(PUBLIC_THREADS, {
          params: { category: params.category, sort: params.sort, page: params.page, size: THREADS_PAGE_SIZE },
        })
      ).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET /api/v1/public/forum/threads/{number}` (`getThread`). Errors: `404 THREAD_NOT_FOUND`. */
export function useThread(number: number) {
  return useQuery({
    queryKey: forumKeys.thread(number),
    queryFn: async (): Promise<ThreadView> => (await apiClient.get<ThreadView>(`${PUBLIC_THREADS}/${number}`)).data,
    enabled: Number.isSafeInteger(number) && number > 0,
  });
}

/** `POST /api/v1/public/forum/threads/{number}/views` (`pingThreadView`): one view per page load, nothing to refresh. */
export function useThreadViewPing() {
  return useMutation({
    mutationFn: async (number: number): Promise<void> => {
      await apiClient.post(`${PUBLIC_THREADS}/${number}/views`);
    },
  });
}

/**
 * `POST /api/v1/forum/threads` (`startThread`). Errors: `400 VALIDATION_FAILED`, `403 MEMBER_MUTED`,
 * `403 CATEGORY_STAFF_ONLY`, `404 CATEGORY_NOT_FOUND`. Lists and Category counts are stale afterwards.
 */
export function useStartThread() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: StartThreadRequest): Promise<StartedThread> =>
      (await apiClient.post<StartedThread>(MEMBER_THREADS, request)).data,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: forumKeys.all }),
  });
}

/**
 * `PUT /api/v1/forum/threads/{number}` (`editThread`) with the loaded `version`. Errors: `400 VALIDATION_FAILED`,
 * `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`, `409 EDIT_WINDOW_CLOSED`, `409 CONFLICT` (stale version).
 */
export function useEditThread(number: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: EditThreadRequest): Promise<ThreadView> =>
      (await apiClient.put<ThreadView>(`${MEMBER_THREADS}/${number}`, request)).data,
    onSuccess: (thread) => {
      queryClient.setQueryData(forumKeys.thread(number), thread);
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: forumKeys.categories() }),
        queryClient.invalidateQueries({ queryKey: [...forumKeys.threads(), 'list'] }),
      ]);
    },
  });
}

/**
 * `GET /api/v1/public/forum/threads/{number}/replies` (`listReplies`): one page (from 0) of 20 replies by number, hidden
 * ones left out, deleted ones as placeholders. Errors: `404 THREAD_NOT_FOUND`.
 */
export function useReplies(number: number, page: number) {
  return useQuery({
    queryKey: forumKeys.replyPage(number, page),
    queryFn: async (): Promise<ReplyPage> =>
      (
        await apiClient.get<ReplyPage>(`${PUBLIC_THREADS}/${number}/replies`, {
          params: { page, size: REPLIES_PAGE_SIZE },
        })
      ).data,
    placeholderData: keepPreviousData,
  });
}

/** After a reply changes: the thread (its count and the replies) and the lists (activity and counts) are stale. */
function invalidateReplies(queryClient: ReturnType<typeof useQueryClient>, number: number) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: forumKeys.thread(number) }),
    queryClient.invalidateQueries({ queryKey: forumKeys.categories() }),
    queryClient.invalidateQueries({ queryKey: [...forumKeys.threads(), 'list'] }),
  ]);
}

/**
 * `POST /api/v1/forum/threads/{number}/replies` (`postReply`). Errors: `400 VALIDATION_FAILED`, `403 MEMBER_MUTED`,
 * `404 THREAD_NOT_FOUND`, `404 REPLY_NOT_FOUND` (the answered reply), `409 THREAD_LOCKED`.
 */
export function usePostReply(number: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: PostReplyRequest): Promise<ReplyView> =>
      (await apiClient.post<ReplyView>(`${MEMBER_THREADS}/${number}/replies`, request)).data,
    onSuccess: () => invalidateReplies(queryClient, number),
  });
}

/**
 * `PUT /api/v1/forum/threads/{number}/replies/{replyNumber}` (`editReply`) with the loaded `version`. Errors:
 * `400 VALIDATION_FAILED`, `403 MEMBER_MUTED`, `404 REPLY_NOT_FOUND`, `409 EDIT_WINDOW_CLOSED`, `409 CONFLICT`.
 */
export function useEditReply(number: number, replyNumber: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: EditReplyRequest): Promise<ReplyView> =>
      (await apiClient.put<ReplyView>(`${MEMBER_THREADS}/${number}/replies/${replyNumber}`, request)).data,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: forumKeys.replies(number) }),
  });
}

/** `DELETE /api/v1/forum/threads/{number}/replies/{replyNumber}` (`deleteOwnReply`). Errors: `404 REPLY_NOT_FOUND`. */
export function useDeleteReply(number: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (replyNumber: number): Promise<void> => {
      await apiClient.delete(`${MEMBER_THREADS}/${number}/replies/${replyNumber}`);
    },
    onSuccess: () => invalidateReplies(queryClient, number),
  });
}

/** After the Accepted answer changes: the thread page shows it and the lists show "Solved". */
function invalidateLists(queryClient: ReturnType<typeof useQueryClient>) {
  return queryClient.invalidateQueries({ queryKey: [...forumKeys.threads(), 'list'] });
}

/**
 * `PUT /api/v1/forum/threads/{number}/accepted-answer` (`acceptAnswer`): marks a reply as the Accepted answer, replacing
 * the one before. Errors: `400 VALIDATION_FAILED`, `403 FORBIDDEN`, `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`,
 * `404 REPLY_NOT_FOUND`, `409 NOT_A_QA_CATEGORY`.
 */
export function useAcceptAnswer(number: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (replyNumber: number): Promise<ThreadView> => {
      const request: AcceptAnswerRequest = { replyNumber };
      return (await apiClient.put<ThreadView>(`${MEMBER_THREADS}/${number}/accepted-answer`, request)).data;
    },
    onSuccess: (thread) => {
      queryClient.setQueryData(forumKeys.thread(number), thread);
      return invalidateLists(queryClient);
    },
  });
}

/**
 * `DELETE /api/v1/forum/threads/{number}/accepted-answer` (`clearAcceptedAnswer`): `204` also when none is set. Errors:
 * `403 FORBIDDEN`, `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`, `409 NOT_A_QA_CATEGORY`.
 */
export function useClearAcceptedAnswer(number: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<void> => {
      await apiClient.delete(`${MEMBER_THREADS}/${number}/accepted-answer`);
    },
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: forumKeys.thread(number), exact: true }),
        invalidateLists(queryClient),
      ]),
  });
}
