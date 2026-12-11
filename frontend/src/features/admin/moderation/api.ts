import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { forumKeys } from '../../forum/api';
import type {
  DecideReportsRequest,
  DecisionResult,
  ModerationQueueDetail,
  ModerationQueuePage,
  QueueQuery,
  QueueTargetType,
} from './types';

export const moderationKeys = {
  all: ['admin', 'moderation'] as const,
  queue: (query: QueueQuery) => [...moderationKeys.all, 'queue', query] as const,
  item: (targetType: QueueTargetType, targetId: string) =>
    [...moderationKeys.all, 'item', targetType, targetId] as const,
};

const QUEUE = '/api/v1/admin/moderation/queue';

/** `GET /api/v1/admin/moderation/queue` (`listModerationQueue`, `MODERATION_QUEUE`): one page, oldest first. */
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
