import { z } from 'zod';

/** Limits mirror the backend (IDN-01 §3): email ≤ 254, password 10–128, display name 1–50, handle 3–20 of [a-z0-9_]. */
export const registerSchema = z.object({
  email: z
    .string()
    .trim()
    .toLowerCase()
    .min(1, 'Enter your email address.')
    .max(254, 'Use at most 254 characters.')
    .pipe(z.email('Enter a valid email address.')),
  password: z.string().min(10, 'Use at least 10 characters.').max(128, 'Use at most 128 characters.'),
  displayName: z.string().trim().min(1, 'Enter a display name.').max(50, 'Use at most 50 characters.'),
  handle: z.string().regex(/^[a-z0-9_]{3,20}$/, 'Use 3 to 20 lowercase letters, digits or underscores.'),
});

export type RegisterFormValues = z.input<typeof registerSchema>;
export type RegisterFormData = z.output<typeof registerSchema>;

/** Login does not check the password's strength, only that it is present and within the backend's limit. */
export const loginSchema = z.object({
  email: registerSchema.shape.email,
  password: z.string().min(1, 'Enter your password.').max(128, 'Use at most 128 characters.'),
});

export type LoginFormValues = z.input<typeof loginSchema>;
export type LoginFormData = z.output<typeof loginSchema>;

export const forgotPasswordSchema = z.object({
  email: registerSchema.shape.email,
});

export type ForgotPasswordFormValues = z.input<typeof forgotPasswordSchema>;
export type ForgotPasswordFormData = z.output<typeof forgotPasswordSchema>;

/** A new password typed twice (reset and invitation); the policy limits mirror the backend (10 to 128). */
export const setPasswordSchema = z
  .object({
    password: registerSchema.shape.password,
    confirm: z.string().min(1, 'Type the password again.'),
  })
  .refine((values) => values.password === values.confirm, {
    path: ['confirm'],
    message: 'The two passwords do not match.',
  });

export type SetPasswordFormValues = z.input<typeof setPasswordSchema>;
export type SetPasswordFormData = z.output<typeof setPasswordSchema>;

export const resendVerificationSchema = z.object({
  email: registerSchema.shape.email,
});

export type ResendVerificationFormValues = z.input<typeof resendVerificationSchema>;
export type ResendVerificationFormData = z.output<typeof resendVerificationSchema>;

/** The login's second step: a 6-digit code, or a recovery code (`xxxxx-xxxxx`, Base32). */
export const totpCodeSchema = z.object({
  code: z
    .string()
    .trim()
    .regex(/^\d{6}$/, 'Enter the 6-digit code from your authenticator app.'),
});

export const recoveryCodeSchema = z.object({
  code: z
    .string()
    .trim()
    .toUpperCase()
    .regex(/^[A-Z2-7]{5}-[A-Z2-7]{5}$/, 'Enter a recovery code like ABCDE-FGHIJ.'),
});

export type CodeFormValues = z.input<typeof totpCodeSchema>;
export type CodeFormData = z.output<typeof totpCodeSchema>;
