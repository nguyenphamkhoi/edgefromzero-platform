import { z } from 'zod';

/** Mirrors the backend (NTF-06 §3): the address trimmed and lower-cased, at most 254 characters. */
export const subscribeSchema = z.object({
  email: z
    .string()
    .trim()
    .toLowerCase()
    .min(1, 'Enter your email address.')
    .max(254, 'Use at most 254 characters.')
    .pipe(z.email('Enter a valid email address.')),
});

export type SubscribeFormValues = z.input<typeof subscribeSchema>;
export type SubscribeFormData = z.output<typeof subscribeSchema>;
