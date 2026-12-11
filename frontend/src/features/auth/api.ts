import { useMutation, useQuery } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import { useAuthStore } from '../../shared/auth/authStore';
import type {
  AcceptInvitationRequest,
  ConfirmEmailChangeRequest,
  ForgotPasswordRequest,
  LoginRequest,
  LoginResponse,
  LoginTotpRequest,
  OAuthProvider,
  RegisterRequest,
  ResendVerificationRequest,
  ResetPasswordRequest,
  VerifyEmailRequest,
} from './types';

export const authKeys = {
  all: ['auth'] as const,
  login: () => [...authKeys.all, 'login'] as const,
  loginTotp: () => [...authKeys.all, 'login-totp'] as const,
  register: () => [...authKeys.all, 'register'] as const,
  verifyEmail: () => [...authKeys.all, 'verify-email'] as const,
  resendVerification: () => [...authKeys.all, 'resend-verification'] as const,
  forgotPassword: () => [...authKeys.all, 'forgot-password'] as const,
  resetPassword: () => [...authKeys.all, 'reset-password'] as const,
  acceptInvitation: () => [...authKeys.all, 'accept-invitation'] as const,
  confirmEmailChange: () => [...authKeys.all, 'confirm-email-change'] as const,
  providers: () => [...authKeys.all, 'providers'] as const,
};

/**
 * `POST /api/v1/auth/login` answers 200 with an access token (the refresh cookie is set by the server), or with
 * `mfaRequired` and a ticket for the TOTP step (IDN-09). The token goes to the in-memory store only.
 */
export function useLogin() {
  return useMutation({
    mutationKey: authKeys.login(),
    mutationFn: async (request: LoginRequest): Promise<LoginResponse> => {
      const response = await apiClient.post<LoginResponse>('/api/v1/auth/login', request, { withCredentials: true });
      if (response.data.accessToken) useAuthStore.getState().setSession(response.data.accessToken);
      return response.data;
    },
  });
}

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

/** `POST /api/v1/auth/password/forgot` answers 202 whether or not the address has an account. */
export function useForgotPassword() {
  return useMutation({
    mutationKey: authKeys.forgotPassword(),
    mutationFn: async (request: ForgotPasswordRequest): Promise<void> => {
      await apiClient.post('/api/v1/auth/password/forgot', request);
    },
  });
}

/** `POST /api/v1/auth/password/reset` answers 204; `400 TOKEN_INVALID` or `400 PASSWORD_TOO_WEAK` otherwise. */
export function useResetPassword() {
  return useMutation({
    mutationKey: authKeys.resetPassword(),
    mutationFn: async (request: ResetPasswordRequest): Promise<void> => {
      await apiClient.post('/api/v1/auth/password/reset', request);
    },
  });
}

/** `POST /api/v1/auth/invitation/accept` answers 204; the same errors as the reset. */
export function useAcceptInvitation() {
  return useMutation({
    mutationKey: authKeys.acceptInvitation(),
    mutationFn: async (request: AcceptInvitationRequest): Promise<void> => {
      await apiClient.post('/api/v1/auth/invitation/accept', request);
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

/** `POST /api/v1/auth/login/totp`: the ticket of the password step plus a code or a recovery code; same answer as login. */
export function useLoginTotp() {
  return useMutation({
    mutationKey: authKeys.loginTotp(),
    mutationFn: async (request: LoginTotpRequest): Promise<LoginResponse> => {
      const response = await apiClient.post<LoginResponse>('/api/v1/auth/login/totp', request, {
        withCredentials: true,
      });
      if (response.data.accessToken) useAuthStore.getState().setSession(response.data.accessToken);
      return response.data;
    },
  });
}

/** `POST /api/v1/auth/email-change/confirm` answers 204; `400 TOKEN_INVALID` or `409 EMAIL_TAKEN` otherwise. */
export function useConfirmEmailChange() {
  return useMutation({
    mutationKey: authKeys.confirmEmailChange(),
    mutationFn: async (request: ConfirmEmailChangeRequest): Promise<void> => {
      await apiClient.post('/api/v1/auth/email-change/confirm', request);
    },
  });
}

/** `GET /api/v1/public/auth/providers`: the sign-in providers the server has configured (none when empty). */
export function useOAuthProviders() {
  return useQuery({
    queryKey: authKeys.providers(),
    queryFn: async (): Promise<OAuthProvider[]> =>
      (await apiClient.get<OAuthProvider[]>('/api/v1/public/auth/providers')).data,
    staleTime: 5 * 60 * 1000,
  });
}
