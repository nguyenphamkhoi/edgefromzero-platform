import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import { forgetSession } from '../../shared/auth/logout';
import type { MySession } from './types';

export const accountKeys = {
  all: ['account'] as const,
  logoutEverywhere: () => [...accountKeys.all, 'logout-everywhere'] as const,
  sessions: () => [...accountKeys.all, 'sessions'] as const,
};

/**
 * `DELETE /api/v1/me/sessions` answers 204 after revoking every session of the member and clearing this browser's
 * cookie. The local token and the query cache go with it.
 */
export function useLogoutEverywhere() {
  return useMutation({
    mutationKey: accountKeys.logoutEverywhere(),
    mutationFn: async (): Promise<void> => {
      await apiClient.delete('/api/v1/me/sessions', { withCredentials: true });
      forgetSession();
    },
  });
}

/** `GET /api/v1/me/sessions`: the live sessions of the member, most recently used first. */
export function useMySessions() {
  return useQuery({
    queryKey: accountKeys.sessions(),
    queryFn: async (): Promise<MySession[]> => (await apiClient.get<MySession[]>('/api/v1/me/sessions')).data,
  });
}

/**
 * `DELETE /api/v1/me/sessions/{id}` answers 204. Ending the session of this very browser is a logout (the server clears
 * the cookie), so the local token and the query cache go with it.
 */
export function useRevokeSession() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (session: MySession): Promise<void> => {
      await apiClient.delete(`/api/v1/me/sessions/${encodeURIComponent(session.id)}`, { withCredentials: true });
      if (session.current) {
        forgetSession();
      }
    },
    onSuccess: (_data, session) => {
      if (!session.current) {
        void queryClient.invalidateQueries({ queryKey: accountKeys.sessions() });
      }
    },
  });
}
