import type { components } from '../../shared/types/api';

export type LoginRequest = components['schemas']['LoginRequest'];
export type LoginResponse = components['schemas']['LoginResponse'];
export type RegisterRequest = components['schemas']['RegisterRequest'];
export type VerifyEmailRequest = components['schemas']['VerifyEmailRequest'];
export type ResendVerificationRequest = components['schemas']['ResendVerificationRequest'];
export type LoginTotpRequest = components['schemas']['LoginTotpRequest'];
export type ForgotPasswordRequest = components['schemas']['ForgotPasswordRequest'];
export type ResetPasswordRequest = components['schemas']['ResetPasswordRequest'];
export type AcceptInvitationRequest = components['schemas']['AcceptInvitationRequest'];
export type ConfirmEmailChangeRequest = components['schemas']['ConfirmEmailChangeRequest'];
export type OAuthProvider = Required<components['schemas']['ProviderResponse']>;
