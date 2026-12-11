import { useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { forumKeys } from '../api';
import type { ReplyView, ThreadView } from '../types';
import type { HideRequest, LockThreadRequest, MoveThreadRequest, PinThreadRequest } from './types';

// FRM-08: the moderation calls, used only by the lazy group `forum-write`, so the public chunk never carries them.

const ADMIN_THREADS = '/api/v1/admin/forum/threads';

/** After a thread changed: the thread page shows the answer; lists and Category counts (pin, move, hide) are stale. */
function useThreadMutation<T>(number: number, call: (request: T) => Promise<ThreadView>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: call,
    onSuccess: (thread) => {
      queryClient.setQueryData(forumKeys.thread(number), thread);
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: forumKeys.categories() }),
        queryClient.invalidateQueries({ queryKey: [...forumKeys.threads(), 'list'] }),
      ]);
    },
  });
}

/** `PUT …/{number}/pin` (`setThreadPin`). Errors: `400 VALIDATION_FAILED`, `404 THREAD_NOT_FOUND`. */
export function useSetThreadPin(number: number) {
  return useThreadMutation(
    number,
    async (request: PinThreadRequest) =>
      (await apiClient.put<ThreadView>(`${ADMIN_THREADS}/${number}/pin`, request)).data,
  );
}

/** `PUT …/{number}/lock` (`setThreadLock`). Errors: `400 VALIDATION_FAILED`, `404 THREAD_NOT_FOUND`. */
export function useSetThreadLock(number: number) {
  return useThreadMutation(
    number,
    async (request: LockThreadRequest) =>
      (await apiClient.put<ThreadView>(`${ADMIN_THREADS}/${number}/lock`, request)).data,
  );
}

/**
 * `PUT …/{number}/category` (`moveThread`). Errors: `404 THREAD_NOT_FOUND`, `404 CATEGORY_NOT_FOUND`,
 * `409 SAME_CATEGORY`, `409 SYSTEM_CATEGORY_PROTECTED`.
 */
export function useMoveThread(number: number) {
  return useThreadMutation(
    number,
    async (request: MoveThreadRequest) =>
      (await apiClient.put<ThreadView>(`${ADMIN_THREADS}/${number}/category`, request)).data,
  );
}

/** `POST …/{number}/hide` (`hideThread`). Errors: `400 VALIDATION_FAILED`, `404 THREAD_NOT_FOUND`, `409 ALREADY_HIDDEN`. */
export function useHideThread(number: number) {
  return useThreadMutation(
    number,
    async (request: HideRequest) => (await apiClient.post<ThreadView>(`${ADMIN_THREADS}/${number}/hide`, request)).data,
  );
}

/** `POST …/{number}/restore` (`restoreThread`). Errors: `404 THREAD_NOT_FOUND`, `409 NOT_HIDDEN`. */
export function useRestoreThread(number: number) {
  return useThreadMutation(
    number,
    async () => (await apiClient.post<ThreadView>(`${ADMIN_THREADS}/${number}/restore`)).data,
  );
}

/** After a reply was hidden or restored: the thread (its count, accepted answer, replies) and the lists are stale. */
function useReplyMutation<T>(number: number, call: (request: T) => Promise<ReplyView>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: call,
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: forumKeys.thread(number) }),
        queryClient.invalidateQueries({ queryKey: forumKeys.categories() }),
        queryClient.invalidateQueries({ queryKey: [...forumKeys.threads(), 'list'] }),
      ]),
  });
}

/**
 * `POST …/{number}/replies/{replyNumber}/hide` (`hideReply`). Errors: `400 VALIDATION_FAILED`, `404 REPLY_NOT_FOUND`,
 * `409 ALREADY_HIDDEN`.
 */
export function useHideReply(number: number, replyNumber: number) {
  return useReplyMutation(
    number,
    async (request: HideRequest) =>
      (await apiClient.post<ReplyView>(`${ADMIN_THREADS}/${number}/replies/${replyNumber}/hide`, request)).data,
  );
}

/** `POST …/{number}/replies/{replyNumber}/restore` (`restoreReply`). Errors: `404 REPLY_NOT_FOUND`, `409 NOT_HIDDEN`. */
export function useRestoreReply(number: number, replyNumber: number) {
  return useReplyMutation(
    number,
    async () => (await apiClient.post<ReplyView>(`${ADMIN_THREADS}/${number}/replies/${replyNumber}/restore`)).data,
  );
}
