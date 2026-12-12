import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { forumKeys } from '../../forum/api';
import { useUnmute } from '../users/api';
import type {
  ActiveMutePage,
  BulkDismissal,
  DecideReportsRequest,
  DecisionResult,
  DismissTarget,
  HiddenContentItem,
  HiddenContentPage,
  HiddenQuery,
  ModerationQueueDetail,
  ModerationQueuePage,
  MuteQuery,
  QueueQuery,
  QueueTargetType,
} from './types';

export const moderationKeys = {
  all: ['admin', 'moderation'] as const,
  queues: () => [...moderationKeys.all, 'queue'] as const,
  queue: (query: QueueQuery) => [...moderationKeys.queues(), query] as const,
  items: () => [...moderationKeys.all, 'item'] as const,
  item: (targetType: QueueTargetType, targetId: string) => [...moderationKeys.items(), targetType, targetId] as const,
  hiddenLists: () => [...moderationKeys.all, 'hidden'] as const,
  hidden: (query: HiddenQuery) => [...moderationKeys.hiddenLists(), query] as const,
  muteLists: () => [...moderationKeys.all, 'mutes'] as const,
  mutes: (query: MuteQuery) => [...moderationKeys.muteLists(), query] as const,
};

const QUEUE = '/api/v1/admin/moderation/queue';

/**
 * `GET /api/v1/admin/moderation/queue` (`listModerationQueue`, `MODERATION_QUEUE`): one page, oldest first or most
 * reported, ADM-04's filters AND-combined. Errors: `400 VALIDATION_FAILED`, `400 MALFORMED_REQUEST`.
 */
export function useModerationQueue(query: QueueQuery) {
  return useQuery({
    queryKey: moderationKeys.queue(query),
    queryFn: async (): Promise<ModerationQueuePage> =>
      (await apiClient.get<ModerationQueuePage>(QUEUE, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET …/queue/{targetType}/{targetId}` (`getModerationQueueItem`): the content and its open Reports; `404`. */
export function useModerationQueueItem(targetType: QueueTargetType, targetId: string) {
  return useQuery({
    queryKey: moderationKeys.item(targetType, targetId),
    queryFn: async (): Promise<ModerationQueueDetail> =>
      (await apiClient.get<ModerationQueueDetail>(`${QUEUE}/${targetType}/${targetId}`)).data,
  });
}

/**
 * `POST …/queue/{targetType}/{targetId}/decision` (`decideReports`, `FORUM_MODERATE`). Errors: `400`, `404`,
 * `409 REPORTS_ALREADY_DECIDED`, `409 DECISION_NOT_ALLOWED`, `409 AUTHOR_NOT_MUTED`. Afterwards the queue and the
 * forum's pages (a hidden or deleted target) are stale.
 */
export function useDecideReports(targetType: QueueTargetType, targetId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: DecideReportsRequest): Promise<DecisionResult> =>
      (await apiClient.post<DecisionResult>(`${QUEUE}/${targetType}/${targetId}/decision`, request)).data,
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: moderationKeys.all }),
        queryClient.invalidateQueries({ queryKey: forumKeys.all }),
      ]),
  });
}

const PENDING = '/api/v1/admin/moderation/pending';

/** Approve or Reject of a post that waits for a Moderator (FRM-14). */
export type PendingDecision = 'approve' | 'reject';

/**
 * `POST /api/v1/admin/moderation/pending/{targetType}/{targetId}/approve` (`approvePendingPost`) or `…/reject`
 * (`rejectPendingPost`), FRM-14, `FORUM_MODERATE`: Approve shows the post, Reject deletes it. Errors: `404`,
 * `409 NOT_PENDING`. Afterwards the queue and the forum's pages are stale.
 */
export function useDecidePendingPost(targetType: QueueTargetType, targetId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (decision: PendingDecision): Promise<void> => {
      await apiClient.post(`${PENDING}/${targetType}/${targetId}/${decision}`);
    },
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: moderationKeys.all }),
        queryClient.invalidateQueries({ queryKey: forumKeys.all }),
      ]),
  });
}

/**
 * `POST /api/v1/admin/moderation/queue/dismiss` (`dismissReportsInBulk`, ADM-04, `FORUM_MODERATE`): Dismiss for each of
 * 1–50 targets on its own; `200` with the count and the refused targets (`skipped`, each with its code). Errors:
 * `400 VALIDATION_FAILED`, `403 MFA_REQUIRED`. Afterwards the queue and its items are stale; the other tabs are not.
 */
export function useDismissReportsInBulk() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (targets: DismissTarget[]): Promise<BulkDismissal> =>
      (await apiClient.post<BulkDismissal>(`${QUEUE}/dismiss`, { targets })).data,
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: moderationKeys.queues() }),
        queryClient.invalidateQueries({ queryKey: moderationKeys.items() }),
      ]),
  });
}

const HIDDEN = '/api/v1/admin/moderation/hidden';

/**
 * `GET /api/v1/admin/moderation/hidden` (`listHiddenContent`, ADM-04, `MODERATION_QUEUE`): hidden threads and replies,
 * newest hidden first. Errors: `400 VALIDATION_FAILED`.
 */
export function useHiddenContent(query: HiddenQuery) {
  return useQuery({
    queryKey: moderationKeys.hidden(query),
    queryFn: async (): Promise<HiddenContentPage> =>
      (await apiClient.get<HiddenContentPage>(HIDDEN, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

const ADMIN_THREADS = '/api/v1/admin/forum/threads';

/**
 * FRM-08's restore of a hidden thread (`restoreThread`, `POST …/threads/{number}/restore`) or reply (`restoreReply`,
 * `POST …/threads/{number}/replies/{replyNumber}/restore`), `FORUM_MODERATE`. Errors: `404 THREAD_NOT_FOUND`,
 * `404 REPLY_NOT_FOUND`, `409 NOT_HIDDEN`. Afterwards the hidden list refetches and the forum's pages are stale; the
 * queue (its Hidden tag) is only marked stale, so it reloads when its tab opens again.
 */
export function useRestoreHidden() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (item: HiddenContentItem): Promise<void> => {
      if (item.targetType === 'THREAD') {
        await apiClient.post(`${ADMIN_THREADS}/${item.number}/restore`);
      } else if (item.targetType === 'REPLY' && item.replyNumber != null) {
        await apiClient.post(`${ADMIN_THREADS}/${item.number}/replies/${item.replyNumber}/restore`);
      } else {
        throw new Error(`Cannot restore ${item.targetType} ${item.targetId}`);
      }
    },
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: moderationKeys.hiddenLists() }),
        queryClient.invalidateQueries({ queryKey: moderationKeys.queues(), refetchType: 'none' }),
        queryClient.invalidateQueries({ queryKey: moderationKeys.items(), refetchType: 'none' }),
        queryClient.invalidateQueries({ queryKey: forumKeys.all }),
      ]),
  });
}

const MUTES = '/api/v1/admin/sanctions/mutes';

/** `GET /api/v1/admin/sanctions/mutes` (`listActiveMutes`, ADM-04, `SANCTION_VIEW`): the active Mutes, soonest end first. */
export function useActiveMutes(query: MuteQuery) {
  return useQuery({
    queryKey: moderationKeys.mutes(query),
    queryFn: async (): Promise<ActiveMutePage> => (await apiClient.get<ActiveMutePage>(MUTES, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/**
 * Lift a Mute with IDN-16's `useUnmute` (`DELETE /api/v1/admin/users/{id}/mute`, `USER_MUTE`; `404` when none is
 * active), which refreshes the user pages; afterwards the muted list refetches too.
 */
export function useLiftMute(userId: string) {
  const queryClient = useQueryClient();
  const { mutateAsync: unmute } = useUnmute(userId);
  return useMutation({
    mutationFn: () => unmute(),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: moderationKeys.muteLists() }),
  });
}
