import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { MarkedCount, NotificationPage, NotificationQuery, UnreadCount } from './types';

const BASE = '/api/v1/me/notifications';

/** How often the bell asks for the unread count (NTF-01: every 60 s, only while the tab is visible). */
export const UNREAD_POLL_MS = 60_000;

export const notificationKeys = {
  all: ['notifications'] as const,
  lists: () => [...notificationKeys.all, 'list'] as const,
  list: (query: NotificationQuery) => [...notificationKeys.lists(), query] as const,
  unreadCount: () => [...notificationKeys.all, 'unread-count'] as const,
};

/** `GET /api/v1/me/notifications`: one page of the member's own notifications, newest first (size 1–100). */
export function useMyNotifications(query: NotificationQuery, enabled = true) {
  return useQuery({
    queryKey: notificationKeys.list(query),
    queryFn: async (): Promise<NotificationPage> =>
      (await apiClient.get<NotificationPage>(BASE, { params: query })).data,
    placeholderData: keepPreviousData,
    enabled,
  });
}

/**
 * `GET /api/v1/me/notifications/unread-count`, polled every 60 s while `enabled` (a signed-in member). TanStack Query
 * pauses the interval while the tab is hidden and asks again when the window regains focus.
 */
export function useUnreadNotificationCount(enabled: boolean) {
  return useQuery({
    queryKey: notificationKeys.unreadCount(),
    queryFn: async (): Promise<number> => (await apiClient.get<UnreadCount>(`${BASE}/unread-count`)).data.count,
    enabled,
    refetchInterval: UNREAD_POLL_MS,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  });
}

/**
 * `POST /api/v1/me/notifications/{id}/read` answers 204, also when the row is already read; `404 NOT_FOUND` when the
 * row is gone (cleaned up) or not the member's. The count and the lists are fetched again either way.
 */
export function useMarkNotificationRead() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (id: string): Promise<void> => {
      await apiClient.post(`${BASE}/${encodeURIComponent(id)}/read`);
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: notificationKeys.all }),
  });
}

/** `POST /api/v1/me/notifications/read-all` marks every unread row of the member and answers how many it marked. */
export function useMarkAllNotificationsRead() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<number> => (await apiClient.post<MarkedCount>(`${BASE}/read-all`)).data.marked,
    onSettled: () => queryClient.invalidateQueries({ queryKey: notificationKeys.all }),
  });
}
