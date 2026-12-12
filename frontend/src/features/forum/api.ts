import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type {
  AcceptAnswerRequest,
  EditReplyRequest,
  EditThreadRequest,
  ForumCategory,
  ForumImageView,
  ForumSettings,
  ForumTag,
  MarkThreadSeenRequest,
  ForumRevisionPage,
  PostReplyRequest,
  ReactionKind,
  Reactions,
  ReplyPage,
  ReplyView,
  StartedThread,
  StartThreadRequest,
  SubscriptionView,
  ThreadPage,
  ThreadPeriod,
  ThreadSort,
  ThreadView,
  WatchLevel,
} from './types';
import { toggled } from './reactions';
import { REPLIES_PAGE_SIZE, REVISIONS_PAGE_SIZE, THREADS_PAGE_SIZE } from './types';

export interface ThreadListParams {
  /** A Category's slug; absent for the threads of every Category (FRM-02 `TagThreadsPage`). */
  category?: string;
  /** A Tag's slug (FRM-02); absent for no Tag filter. */
  tag?: string;
  sort: ThreadSort;
  /** Only with `sort: 'top'` (FRM-06); the server's default is `week`. */
  period?: ThreadPeriod;
  /** From 0. */
  page: number;
}

export const forumKeys = {
  all: ['forum'] as const,
  categories: () => [...forumKeys.all, 'categories'] as const,
  tags: () => [...forumKeys.all, 'tags'] as const,
  threads: () => [...forumKeys.all, 'threads'] as const,
  threadList: (params: ThreadListParams) => [...forumKeys.threads(), 'list', params] as const,
  thread: (number: number) => [...forumKeys.threads(), 'detail', number] as const,
  replies: (number: number) => [...forumKeys.thread(number), 'replies'] as const,
  replyPage: (number: number, page: number) => [...forumKeys.replies(number), page] as const,
  /** The edit histories of a thread's posts (FRM-09); `replyNumber` null is the first post. */
  revisions: (number: number) => [...forumKeys.thread(number), 'revisions'] as const,
  revisionPage: (number: number, replyNumber: number | null, page: number) =>
    [...forumKeys.revisions(number), replyNumber ?? 'first', page] as const,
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

/** `GET /api/v1/public/forum/tags` (`listTags`): every Tag by name with its count of visible threads (FRM-02). */
export function useForumTags() {
  return useQuery({
    queryKey: forumKeys.tags(),
    queryFn: async (): Promise<ForumTag[]> => (await apiClient.get<ForumTag[]>('/api/v1/public/forum/tags')).data,
  });
}

/**
 * `GET /api/v1/public/forum/threads` (`listThreads`): the visible threads of one Category and/or one Tag, newest
 * activity first, 20 a page. Errors: `404 CATEGORY_NOT_FOUND`, `404 TAG_NOT_FOUND`.
 */
export function useThreads(params: ThreadListParams) {
  return useQuery({
    queryKey: forumKeys.threadList(params),
    queryFn: async (): Promise<ThreadPage> =>
      (
        await apiClient.get<ThreadPage>(PUBLIC_THREADS, {
          params: {
            ...(params.category ? { category: params.category } : {}),
            ...(params.tag ? { tag: params.tag } : {}),
            sort: params.sort,
            ...(params.sort === 'top' && params.period ? { period: params.period } : {}),
            page: params.page,
            size: THREADS_PAGE_SIZE,
          },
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
 * `403 CATEGORY_STAFF_ONLY`, `404 CATEGORY_NOT_FOUND`; FRM-14 `429 RATE_LIMITED`, `400 LINK_LIMIT_EXCEEDED`,
 * `400 IMAGES_NOT_ALLOWED`, `400 VIDEO_NOT_ALLOWED`, `400 CAPTCHA_FAILED`. A thread with `pending` waits for a
 * Moderator. Lists and Category counts are stale afterwards.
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
 * `PUT /api/v1/forum/threads/{number}` (`editThread`) with the loaded `version`; `tagIds` replaces the Tags, its absence
 * keeps them (FRM-02). Errors: `400 VALIDATION_FAILED`,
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
        queryClient.invalidateQueries({ queryKey: forumKeys.revisions(number) }),
        queryClient.invalidateQueries({ queryKey: forumKeys.categories() }),
        queryClient.invalidateQueries({ queryKey: forumKeys.tags() }),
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
 * `404 THREAD_NOT_FOUND`, `404 REPLY_NOT_FOUND` (the answered reply), `409 THREAD_LOCKED`; FRM-14 adds the limits of
 * `startThread`. A reply with `pending` waits for a Moderator.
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
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: forumKeys.replies(number) }),
        queryClient.invalidateQueries({ queryKey: forumKeys.revisions(number) }),
      ]),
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

type Client = ReturnType<typeof useQueryClient>;

/** Writes `next(current)` into the thread page's Reactions (the first post). */
function setThreadReactions(client: Client, number: number, next: (current: Reactions) => Reactions) {
  client.setQueryData<ThreadView>(forumKeys.thread(number), (thread) =>
    thread ? { ...thread, reactions: next(thread.reactions) } : thread,
  );
}

/** Writes `next(current)` into reply `replyNumber`'s Reactions on every cached reply page of the thread. */
function setReplyReactions(
  client: Client,
  number: number,
  replyNumber: number,
  next: (current: Reactions) => Reactions,
) {
  client.setQueriesData<ReplyPage>({ queryKey: forumKeys.replies(number) }, (page) =>
    page
      ? {
          ...page,
          items: page.items.map((r) => (r.number === replyNumber ? { ...r, reactions: next(r.reactions) } : r)),
        }
      : page,
  );
}

/**
 * The toggle of one post's Reaction (FRM-06 §6): the cache changes at once (optimistic), goes back to the snapshot on an
 * error, takes the server's `{counts, mine}` on success, and the thread's keys (the thread and its reply pages) are
 * invalidated when it settles.
 */
function useToggleReaction(
  number: number,
  url: string,
  write: (client: Client, next: (r: Reactions) => Reactions) => void,
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (kind: ReactionKind): Promise<Reactions> => (await apiClient.post<Reactions>(url, { kind })).data,
    onMutate: async (kind) => {
      await queryClient.cancelQueries({ queryKey: forumKeys.thread(number) });
      const snapshot = queryClient.getQueriesData({ queryKey: forumKeys.thread(number) });
      write(queryClient, (current) => toggled(current, kind));
      return { snapshot };
    },
    onError: (_error, _kind, context) => {
      context?.snapshot.forEach(([key, data]) => queryClient.setQueryData(key, data));
    },
    onSuccess: (answer) => write(queryClient, () => answer),
    onSettled: () => queryClient.invalidateQueries({ queryKey: forumKeys.thread(number) }),
  });
}

/** What a Watch level is set on (FRM-10): a thread by number or a category by slug. */
export type WatchTarget = { thread: number } | { category: string };

export const subscriptionKeys = {
  all: ['forum-subscriptions'] as const,
  target: (target: WatchTarget) => [...subscriptionKeys.all, target] as const,
  settings: () => [...subscriptionKeys.all, 'settings'] as const,
};

function subscriptionPath(target: WatchTarget): string {
  return 'thread' in target
    ? `${MEMBER_THREADS}/${target.thread}/subscription`
    : `/api/v1/forum/categories/${encodeURIComponent(target.category)}/subscription`;
}

/**
 * `GET /api/v1/forum/threads/{number}/subscription` (`getMyThreadSubscription`) or
 * `GET /api/v1/forum/categories/{slug}/subscription` (`getMyCategorySubscription`): the signed-in member's effective
 * level. Errors: `404 THREAD_NOT_FOUND`, `404 CATEGORY_NOT_FOUND`.
 */
export function useMySubscription(target: WatchTarget, enabled: boolean) {
  return useQuery({
    queryKey: subscriptionKeys.target(target),
    queryFn: async (): Promise<SubscriptionView> =>
      (await apiClient.get<SubscriptionView>(subscriptionPath(target))).data,
    enabled,
  });
}

/**
 * `PUT` (`setMyThreadSubscription`, `setMyCategorySubscription`) a level, or `null` to `DELETE`
 * (`clearMyThreadSubscription`, `clearMyCategorySubscription`) the member's row so the level is inherited again.
 * Optimistic: the new level shows at once and the previous one comes back on an error. A category change also moves
 * what its threads inherit. Errors: `400 VALIDATION_FAILED`, `403`, `404 THREAD_NOT_FOUND`, `404 CATEGORY_NOT_FOUND`.
 */
export function useSetMySubscription(target: WatchTarget) {
  const queryClient = useQueryClient();
  const key = subscriptionKeys.target(target);
  return useMutation({
    mutationFn: async (level: WatchLevel | null): Promise<SubscriptionView | null> => {
      if (level === null) {
        await apiClient.delete(subscriptionPath(target));
        return null;
      }
      return (await apiClient.put<SubscriptionView>(subscriptionPath(target), { level })).data;
    },
    onMutate: async (level) => {
      await queryClient.cancelQueries({ queryKey: key });
      const previous = queryClient.getQueryData<SubscriptionView>(key);
      if (level !== null) {
        queryClient.setQueryData<SubscriptionView>(key, { level, inherited: false });
      }
      return { previous };
    },
    onError: (_error, _level, context) => {
      queryClient.setQueryData(key, context?.previous);
    },
    onSettled: () =>
      'thread' in target
        ? queryClient.invalidateQueries({ queryKey: key })
        : queryClient.invalidateQueries({ queryKey: subscriptionKeys.all }),
  });
}

/** `GET /api/v1/me/forum-settings` (`getMyForumSettings`). */
export function useMyForumSettings() {
  return useQuery({
    queryKey: subscriptionKeys.settings(),
    queryFn: async (): Promise<ForumSettings> => (await apiClient.get<ForumSettings>('/api/v1/me/forum-settings')).data,
  });
}

/** `PUT /api/v1/me/forum-settings` (`setMyForumSettings`). Errors: `400 VALIDATION_FAILED`. */
export function useSetMyForumSettings() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (settings: ForumSettings): Promise<ForumSettings> =>
      (await apiClient.put<ForumSettings>('/api/v1/me/forum-settings', settings)).data,
    onSuccess: (settings) => queryClient.setQueryData(subscriptionKeys.settings(), settings),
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

/**
 * `POST /api/v1/forum/threads/{number}/reactions` (`toggleThreadReaction`): adds or takes back one Reaction on the first
 * post. Errors: `400 VALIDATION_FAILED`, `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`, `409 OWN_POST_REACTION`.
 */
export function useToggleThreadReaction(number: number) {
  return useToggleReaction(number, `${MEMBER_THREADS}/${number}/reactions`, (client, next) =>
    setThreadReactions(client, number, next),
  );
}

/**
 * `POST /api/v1/forum/threads/{number}/replies/{replyNumber}/reactions` (`toggleReplyReaction`). Errors:
 * `400 VALIDATION_FAILED`, `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`, `404 REPLY_NOT_FOUND`, `409 OWN_POST_REACTION`.
 */
export function useToggleReplyReaction(number: number, replyNumber: number) {
  return useToggleReaction(number, `${MEMBER_THREADS}/${number}/replies/${replyNumber}/reactions`, (client, next) =>
    setReplyReactions(client, number, replyNumber, next),
  );
}

/**
 * FRM-15: `POST /api/v1/forum/threads/{number}/seen` (`markThreadSeen`), the "seen" ping of a signed-in member. Errors:
 * `400 VALIDATION_FAILED`, `404 THREAD_NOT_FOUND`; a failed ping shows nothing. The lists' unread counts are stale
 * afterwards.
 */
export function useMarkThreadSeen(number: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: MarkThreadSeenRequest): Promise<void> => {
      await apiClient.post(`${MEMBER_THREADS}/${number}/seen`, request);
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: [...forumKeys.threads(), 'list'] }),
  });
}

/**
 * FRM-09: one page (from 0) of a post's edit history, newest first. `replyNumber` null reads the first post
 * (`listThreadRevisions`), otherwise the reply (`listReplyRevisions`). Only the author and moderators may read it.
 * Errors: `404 THREAD_NOT_FOUND`, `404 REPLY_NOT_FOUND` (also for anyone else, and for a deleted reply).
 */
export function usePostRevisions(number: number, replyNumber: number | null, page: number) {
  const path =
    replyNumber === null
      ? `${MEMBER_THREADS}/${number}/revisions`
      : `${MEMBER_THREADS}/${number}/replies/${replyNumber}/revisions`;
  return useQuery({
    queryKey: forumKeys.revisionPage(number, replyNumber, page),
    queryFn: async (): Promise<ForumRevisionPage> =>
      (await apiClient.get<ForumRevisionPage>(path, { params: { page, size: REVISIONS_PAGE_SIZE } })).data,
    placeholderData: keepPreviousData,
  });
}
/**
 * `POST /api/v1/forum/images` (`uploadForumImage`, FRM-14, `FORUM_PARTICIPATE` and trust level 1 or more): multipart
 * `file` (PNG or JPEG, at most 10 MB). Errors: `400 IMAGE_INVALID`, `403 IMAGES_NOT_ALLOWED`, `403 MEMBER_MUTED`,
 * `413 IMAGE_TOO_LARGE`, `409 QUOTA_EXCEEDED`, `429 RATE_LIMITED`.
 */
export function useUploadForumImage() {
  return useMutation({
    mutationFn: async ({ file, onProgress }: { file: File; onProgress?: (percent: number) => void }) => {
      const body = new FormData();
      body.append('file', file);
      const response = await apiClient.post<ForumImageView>('/api/v1/forum/images', body, {
        onUploadProgress: (event) => {
          if (onProgress && event.total) onProgress(Math.round((event.loaded * 100) / event.total));
        },
      });
      return response.data;
    },
  });
}
