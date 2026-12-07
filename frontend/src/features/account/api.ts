import { useMutation } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import { forgetSession } from '../../shared/auth/logout';

export const accountKeys = {
  all: ['account'] as const,
  logoutEverywhere: () => [...accountKeys.all, 'logout-everywhere'] as const,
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
