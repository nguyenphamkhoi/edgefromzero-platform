import { z } from 'zod';

/** The limits equal the API's (CMS-06 §3). */
export const LIMITS = { pathMax: 100, slugMax: 80 } as const;

const SLUG = /^[a-z0-9]+(-[a-z0-9]+)*$/;
const POST_PATH = /^\/posts\/[a-z0-9]+(-[a-z0-9]+)*\/$/;
const PATH_MESSAGE = 'Enter a post address like /posts/my-post/.';

/** `/posts/<slug>` is read as `/posts/<slug>/`, as the server does. */
export function normalizePath(value: string): string {
  const path = value.trim();
  return path.endsWith('/') ? path : `${path}/`;
}

const postPath = z
  .string()
  .trim()
  .min(1, PATH_MESSAGE)
  .transform(normalizePath)
  .pipe(z.string().max(LIMITS.pathMax, `Use at most ${LIMITS.pathMax} characters.`).regex(POST_PATH, PATH_MESSAGE));

export const createRedirectSchema = z
  .object({ fromPath: postPath, toPath: postPath })
  .refine((v) => v.fromPath !== v.toPath, {
    path: ['toPath'],
    message: 'The target must differ from the old address.',
  });

export const updateRedirectSchema = z.object({ toPath: postPath });

export const changeSlugSchema = z.object({
  newSlug: z
    .string()
    .trim()
    .min(1, 'Enter the new address.')
    .max(LIMITS.slugMax, `Use at most ${LIMITS.slugMax} characters.`)
    .regex(SLUG, 'Use lowercase letters and digits, words joined by single dashes.'),
});

export type CreateRedirectFormValues = z.input<typeof createRedirectSchema>;
export type CreateRedirectFormData = z.output<typeof createRedirectSchema>;
export type UpdateRedirectFormValues = z.input<typeof updateRedirectSchema>;
export type UpdateRedirectFormData = z.output<typeof updateRedirectSchema>;
export type ChangeSlugFormValues = z.input<typeof changeSlugSchema>;
export type ChangeSlugFormData = z.output<typeof changeSlugSchema>;
