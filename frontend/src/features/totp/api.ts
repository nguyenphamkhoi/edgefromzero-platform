import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient, refreshAccessToken } from '../../shared/api/client';
import type { CodeRequest, RecoveryCodesResponse, SetupRequest, SetupResponse, TotpStatus } from './types';

export const totpKeys = {
  all: ['totp'] as const,
  status: () => [...totpKeys.all, 'status'] as const,
  setup: () => [...totpKeys.all, 'setup'] as const,
  confirm: () => [...totpKeys.all, 'confirm'] as const,
  disable: () => [...totpKeys.all, 'disable'] as const,
};

/** `GET /api/v1/me/totp`: whether two-factor authentication is on, since when, and the recovery codes left. */
export function useTotpStatus() {
  return useQuery({
    queryKey: totpKeys.status(),
    queryFn: async (): Promise<TotpStatus> => (await apiClient.get<TotpStatus>('/api/v1/me/totp')).data,
  });
}

/**
 * `POST /api/v1/me/totp/setup`: a new secret (replacing an unconfirmed one); shown once, never fetched again. The body
 * holds the current password; an account without one (Google or GitHub only) sends none and needs a recent login.
 */
export function useTotpSetup() {
  return useMutation({
    mutationKey: totpKeys.setup(),
    mutationFn: async (request: SetupRequest): Promise<SetupResponse> =>
      (await apiClient.post<SetupResponse>('/api/v1/me/totp/setup', request)).data,
  });
}

/**
 * `POST /api/v1/me/totp/confirm`: the ten recovery codes, shown once. The server marks this session as having passed the
 * second factor, so a refresh gives a token with `mfa: true` (and a staff member's permissions).
 */
export function useTotpConfirm() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationKey: totpKeys.confirm(),
    mutationFn: async (request: CodeRequest): Promise<RecoveryCodesResponse> =>
      (await apiClient.post<RecoveryCodesResponse>('/api/v1/me/totp/confirm', request)).data,
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: totpKeys.status() });
      await refreshAccessToken().catch(() => undefined);
    },
  });
}

/** `DELETE /api/v1/me/totp`: a code or a recovery code; answers 204. */
export function useTotpDisable() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationKey: totpKeys.disable(),
    mutationFn: async (request: CodeRequest): Promise<void> => {
      await apiClient.delete('/api/v1/me/totp', { data: request });
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: totpKeys.status() }),
  });
}
