import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type {
  DigestSettings,
  MarkedCount,
  NotificationChannel,
  NotificationPage,
  NotificationPreference,
  NotificationPreferenceType,
  NotificationQuery,
  SetDigestFrequencyRequest,
  UnreadCount,
} from './types';

const BASE = '/api/v1/me/notifications';
const PREFERENCES = '/api/v1/me/notification-preferences';
const UNSUBSCRIBE = '/api/v1/public/unsubscribe';
const DIGEST_SETTINGS = '/api/v1/me/digest-settings';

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

export const preferenceKeys = {
  all: ['notification-preferences'] as const,
  list: () => [...preferenceKeys.all, 'list'] as const,
};

/**
 * `GET /api/v1/me/notification-preferences`: one row per notification type the member sees (the moderation queue only
 * with that permission), with the current channel, the default and the allowed channels.
 */
export function useMyNotificationPreferences() {
  return useQuery({
    queryKey: preferenceKeys.list(),
    queryFn: async (): Promise<NotificationPreference[]> =>
      (await apiClient.get<NotificationPreference[]>(PREFERENCES)).data,
  });
}

export interface PreferenceChange {
  type: NotificationPreferenceType;
  channel: NotificationChannel;
}

/**
 * `PUT /api/v1/me/notification-preferences/{type}` answers the changed row; `400 CHANNEL_NOT_ALLOWED` for a channel the
 * type does not offer, `404 NOT_FOUND` for a type the member does not see. The list is fetched again either way.
 */
export function useSetNotificationPreference() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ type, channel }: PreferenceChange): Promise<NotificationPreference> =>
      (await apiClient.put<NotificationPreference>(`${PREFERENCES}/${encodeURIComponent(type)}`, { channel })).data,
    onSuccess: (row) =>
      queryClient.setQueryData<NotificationPreference[]>(preferenceKeys.list(), (rows) =>
        rows?.map((r) => (r.type === row.type ? row : r)),
      ),
    onSettled: () => queryClient.invalidateQueries({ queryKey: preferenceKeys.all }),
  });
}

export const digestKeys = {
  all: ['digest-settings'] as const,
  settings: () => [...digestKeys.all, 'settings'] as const,
};

/** `GET /api/v1/me/digest-settings` (`getMyDigestSettings`): the digest frequency, `WEEKLY` when never set (NTF-05). */
export function useMyDigestSettings() {
  return useQuery({
    queryKey: digestKeys.settings(),
    queryFn: async (): Promise<DigestSettings> => (await apiClient.get<DigestSettings>(DIGEST_SETTINGS)).data,
  });
}

/** `PUT /api/v1/me/digest-settings` (`setMyDigestFrequency`) answers the saved settings. Errors: `400 VALIDATION_FAILED`. */
export function useSetMyDigestFrequency() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: SetDigestFrequencyRequest): Promise<DigestSettings> =>
      (await apiClient.put<DigestSettings>(DIGEST_SETTINGS, request)).data,
    onSuccess: (settings) => queryClient.setQueryData(digestKeys.settings(), settings),
  });
}

/**
 * `POST /api/v1/public/unsubscribe/{token}` (no login): answers `200 {}` for every token, so the page cannot tell a valid
 * link from an invalid one (ADR 0030).
 */
export function useUnsubscribeByToken() {
  return useMutation({
    mutationFn: async (token: string): Promise<void> => {
      await apiClient.post(`${UNSUBSCRIBE}/${encodeURIComponent(token)}`);
    },
  });
}
