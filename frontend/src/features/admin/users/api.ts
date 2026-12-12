import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { SanctionRequest, TrustLevelRequest, TrustLevelResponse, UserDetail, UserPage, UserQuery } from './types';

export const usersKeys = {
  all: ['admin', 'users'] as const,
  list: (query: UserQuery) => [...usersKeys.all, 'list', query] as const,
  detail: (id: string) => [...usersKeys.all, 'detail', id] as const,
};

const base = '/api/v1/admin/users';

/** `GET /api/v1/admin/users`: one page of accounts, newest first. */
export function useUsers(query: UserQuery) {
  return useQuery({
    queryKey: usersKeys.list(query),
    queryFn: async (): Promise<UserPage> => (await apiClient.get<UserPage>(base, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET /api/v1/admin/users/{id}`: roles, sessions, linked logins, TOTP state and sanctions of one account. */
export function useUserDetail(id: string) {
  return useQuery({
    queryKey: usersKeys.detail(id),
    queryFn: async (): Promise<UserDetail> => (await apiClient.get<UserDetail>(`${base}/${id}`)).data,
  });
}

/** Every action refreshes the detail and the list, whose flags and roles may have changed. */
function useAction<TVariables>(action: (variables: TVariables) => Promise<unknown>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (variables: TVariables): Promise<void> => {
      await action(variables);
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: usersKeys.all }),
  });
}

/** `PUT /{id}/roles` (IDN-10). Errors: `409 LAST_ADMINISTRATOR`, `400 VALIDATION_FAILED`, `404`. */
export function useSetRoles(id: string) {
  return useAction((roles: string[]) => apiClient.put(`${base}/${id}/roles`, { roles }));
}

/** `POST /{id}/ban` (IDN-16). Errors: `409 ALREADY_BANNED`, `409 SANCTION_TARGET_PROTECTED`, `400`. */
export function useBan(id: string) {
  return useAction((request: SanctionRequest) => apiClient.post(`${base}/${id}/ban`, request));
}

/** `DELETE /{id}/ban`: `404` when there is no active ban. */
export function useUnban(id: string) {
  return useAction<void>(() => apiClient.delete(`${base}/${id}/ban`));
}

/** `POST /{id}/mute` (IDN-16); a mute needs an end date. Errors: `409 ALREADY_MUTED`, `409 SANCTION_TARGET_PROTECTED`. */
export function useMute(id: string) {
  return useAction((request: SanctionRequest) => apiClient.post(`${base}/${id}/mute`, request));
}

/** `DELETE /{id}/mute`: `404` when there is no active mute. */
export function useUnmute(id: string) {
  return useAction<void>(() => apiClient.delete(`${base}/${id}/mute`));
}

/** `POST /{id}/verification-email` answers 202; `409 ALREADY_VERIFIED`. */
export function useResendVerification(id: string) {
  return useAction<void>(() => apiClient.post(`${base}/${id}/verification-email`));
}

/** `DELETE /{id}/totp` answers 204 and ends the account's sessions; `409 TOTP_NOT_ENABLED`. */
export function useResetTotp(id: string) {
  return useAction<void>(() => apiClient.delete(`${base}/${id}/totp`));
}

/** `DELETE /{id}/sessions` answers 204. */
export function useRevokeUserSessions(id: string) {
  return useAction<void>(() => apiClient.delete(`${base}/${id}/sessions`));
}

/**
 * `PUT /{id}/trust-level` (IDN-15): sets the level and the lock; level 3 always comes back locked. The answer is written
 * into the cached detail at once, then the detail and the list are refreshed. Errors: `400 VALIDATION_FAILED`, `403
 * MFA_REQUIRED`, `404 NOT_FOUND`.
 */
export function useSetTrustLevel(id: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: TrustLevelRequest): Promise<TrustLevelResponse> =>
      (await apiClient.put<TrustLevelResponse>(`${base}/${id}/trust-level`, request)).data,
    onSuccess: (response) => {
      queryClient.setQueryData<UserDetail>(usersKeys.detail(id), (user) =>
        user ? { ...user, trustLevel: response.trustLevel, trustLevelLocked: response.trustLevelLocked } : user,
      );
      return queryClient.invalidateQueries({ queryKey: usersKeys.all });
    },
  });
}
