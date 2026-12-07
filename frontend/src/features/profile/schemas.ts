import { z } from 'zod';

/** Limits mirror the backend (IDN-11 §3): display name 1-50, handle 3-20 of [a-z0-9_], bio 300, website 200. */
export const profileSchema = z.object({
  displayName: z.string().trim().min(1, 'Enter a display name.').max(50, 'Use at most 50 characters.'),
  handle: z.string().regex(/^[a-z0-9_]{3,20}$/, 'Use 3 to 20 lowercase letters, digits or underscores.'),
  bio: z.string().trim().max(300, 'Use at most 300 characters.'),
  websiteUrl: z
    .string()
    .trim()
    .max(200, 'Use at most 200 characters.')
    .refine(
      (value) => value === '' || /^https?:\/\/[^\s/]+\S*$/i.test(value),
      'Enter a link that starts with http:// or https://.',
    ),
  timeZone: z.string().min(1, 'Choose a time zone.'),
});

export type ProfileFormValues = z.input<typeof profileSchema>;
export type ProfileFormData = z.output<typeof profileSchema>;

/** Avatars are PNG or JPEG; the server also checks, this only spares a round trip. */
export const AVATAR_TYPES = ['image/png', 'image/jpeg'];
export const AVATAR_MAX_BYTES = 10 * 1024 * 1024;

export function avatarProblem(file: { type: string; size: number }): string | undefined {
  if (!AVATAR_TYPES.includes(file.type)) return 'Choose a PNG or JPEG image.';
  if (file.size > AVATAR_MAX_BYTES) return 'Choose an image of at most 10 MB.';
  return undefined;
}
