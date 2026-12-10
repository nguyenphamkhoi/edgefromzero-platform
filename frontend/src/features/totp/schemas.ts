import { z } from 'zod';

/** Confirming setup needs the 6-digit code of the app. */
export const confirmSchema = z.object({
  code: z
    .string()
    .trim()
    .regex(/^\d{6}$/, 'Enter the 6-digit code from your authenticator app.'),
});

/** Turning two-factor authentication off takes a code or a recovery code (`xxxxx-xxxxx`). */
export const disableSchema = z.object({
  code: z
    .string()
    .trim()
    .toUpperCase()
    .regex(/^(\d{6}|[A-Z2-7]{5}-[A-Z2-7]{5})$/, 'Enter a 6-digit code or a recovery code like ABCDE-FGHIJ.'),
});

/** The password is optional: an account that signs in only with Google or GitHub has none. */
export const setupSchema = z.object({
  password: z.string().max(1024, 'Use at most 1024 characters.'),
});

export type SetupFormValues = z.input<typeof setupSchema>;
export type SetupFormData = z.output<typeof setupSchema>;

export type CodeFormValues = z.input<typeof confirmSchema>;
export type CodeFormData = z.output<typeof confirmSchema>;

/** The secret in groups of four, easier to type into an app: `ABCD EFGH ...`. */
export function groupSecret(secret: string): string {
  return secret.replace(/(.{4})/g, '$1 ').trim();
}
