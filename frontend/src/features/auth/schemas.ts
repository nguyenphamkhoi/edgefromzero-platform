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

export const resendVerificationSchema = z.object({
  email: registerSchema.shape.email,
});

export type ResendVerificationFormValues = z.input<typeof resendVerificationSchema>;
export type ResendVerificationFormData = z.output<typeof resendVerificationSchema>;
