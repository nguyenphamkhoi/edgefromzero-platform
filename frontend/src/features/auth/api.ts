import { useMutation } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { RegisterRequest, ResendVerificationRequest, VerifyEmailRequest } from './types';

export const authKeys = {
  all: ['auth'] as const,
  register: () => [...authKeys.all, 'register'] as const,
  verifyEmail: () => [...authKeys.all, 'verify-email'] as const,
  resendVerification: () => [...authKeys.all, 'resend-verification'] as const,
};

/** `POST /api/v1/auth/register` answers 202 with an empty body, whether or not the address is already registered. */
export function useRegister() {
  return useMutation({
    mutationKey: authKeys.register(),
    mutationFn: async (request: RegisterRequest): Promise<void> => {
      await apiClient.post('/api/v1/auth/register', request);
    },
  });
}

/** `POST /api/v1/auth/verify-email` answers 204; an unknown, used or expired token is `400 TOKEN_INVALID`. */
export function useVerifyEmail() {
  return useMutation({
    mutationKey: authKeys.verifyEmail(),
    mutationFn: async (request: VerifyEmailRequest): Promise<void> => {
      await apiClient.post('/api/v1/auth/verify-email', request);
    },
  });
}

/** `POST /api/v1/auth/verify-email/resend` answers 202 whether or not the address is registered. */
export function useResendVerification() {
  return useMutation({
    mutationKey: authKeys.resendVerification(),
    mutationFn: async (request: ResendVerificationRequest): Promise<void> => {
      await apiClient.post('/api/v1/auth/verify-email/resend', request);
    },
  });
}
