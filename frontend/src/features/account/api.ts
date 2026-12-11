import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import { forgetSession } from '../../shared/auth/logout';
import type {
  ChangePasswordRequest,
  DeletionRequest,
  DeletionScheduled,
  EmailChangeRequest,
  LinkedLogin,
  MySession,
} from './types';

export const accountKeys = {
  all: ['account'] as const,
  logoutEverywhere: () => [...accountKeys.all, 'logout-everywhere'] as const,
  sessions: () => [...accountKeys.all, 'sessions'] as const,
  changePassword: () => [...accountKeys.all, 'change-password'] as const,
  changeEmail: () => [...accountKeys.all, 'change-email'] as const,
  oauthLinks: () => [...accountKeys.all, 'oauth-links'] as const,
  deletion: () => [...accountKeys.all, 'deletion'] as const,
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
 * `PUT /api/v1/me/password` answers 204 and revokes every other session; this one stays. Errors: `400
 * CURRENT_PASSWORD_INVALID`, `400 PASSWORD_TOO_WEAK`, `409 PASSWORD_NOT_SET`, `429 RATE_LIMITED`.
 */
export function useChangePassword() {
  return useMutation({
    mutationKey: accountKeys.changePassword(),
    mutationFn: async (request: ChangePasswordRequest): Promise<void> => {
      await apiClient.put('/api/v1/me/password', request);
    },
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

/**
 * `POST /api/v1/me/email-change` answers 202 whether or not the new address is free; the address changes only when the
 * link sent to it is opened. Errors: `400 EMAIL_UNCHANGED`, `400 CURRENT_PASSWORD_INVALID`, `409 PASSWORD_NOT_SET`.
 */
export function useRequestEmailChange() {
  return useMutation({
    mutationKey: accountKeys.changeEmail(),
    mutationFn: async (request: EmailChangeRequest): Promise<void> => {
      await apiClient.post('/api/v1/me/email-change', request);
    },
  });
}

/** `GET /api/v1/me/oauth-links`: the providers linked to this account. */
export function useOAuthLinks() {
  return useQuery({
    queryKey: accountKeys.oauthLinks(),
    queryFn: async (): Promise<LinkedLogin[]> => (await apiClient.get<LinkedLogin[]>('/api/v1/me/oauth-links')).data,
  });
}

/** `DELETE /api/v1/me/oauth-links/{provider}` answers 204; `409 PASSWORD_REQUIRED` when the account has no password. */
export function useUnlinkOAuth() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (provider: string): Promise<void> => {
      await apiClient.delete(`/api/v1/me/oauth-links/${encodeURIComponent(provider)}`);
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: accountKeys.oauthLinks() }),
  });
}

/**
 * `POST /api/v1/me/deletion` answers 202 with the due date, ends every session and clears this browser's cookie; the
 * caller then leaves the page and calls `forgetSession()` (in that order, so a route guard does not redirect first). Errors: `400 CURRENT_PASSWORD_INVALID`, `403 RECENT_LOGIN_REQUIRED`,
 * `409 LAST_ADMINISTRATOR`, `429 RATE_LIMITED`. A login before the due date cancels the deletion.
 */
export function useRequestDeletion() {
  return useMutation({
    mutationKey: accountKeys.deletion(),
    mutationFn: async (request: DeletionRequest): Promise<DeletionScheduled> => {
      const { data } = await apiClient.post<DeletionScheduled>('/api/v1/me/deletion', request, {
        withCredentials: true,
      });
      return data;
    },
  });
}
