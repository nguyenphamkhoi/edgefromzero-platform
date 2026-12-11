import { z } from 'zod';
import type { ThreadView } from './types';

/** The limits equal the API's (FRM-03 §3). */
export const LIMITS = { titleMin: 10, titleMax: 120, bodyMax: 50_000 } as const;

/** The visible text of editor HTML: tags dropped, entities for spaces made spaces. */
export function textOf(html: string): string {
  return html
    .replace(/<[^>]*>/g, ' ')
    .replace(/&nbsp;|&#160;/g, ' ')
    .trim();
}

/** The composer's fields; the edit dialog keeps the thread's Category, which an edit does not send. */
export const threadSchema = z.object({
  categoryId: z.string().min(1, 'Choose a category.'),
  title: z
    .string()
    .transform((value) => value.trim().replace(/\s+/g, ' '))
    .pipe(
      z
        .string()
        .min(LIMITS.titleMin, `Use at least ${LIMITS.titleMin} characters.`)
        .max(LIMITS.titleMax, `Use at most ${LIMITS.titleMax} characters.`),
    ),
  bodyHtml: z
    .string()
    .max(LIMITS.bodyMax, 'The post is too long.')
    .refine((html) => textOf(html).length > 0, 'Write the first post.'),
});

export type ThreadFormValues = z.input<typeof threadSchema>;
export type ThreadFormData = z.output<typeof threadSchema>;

export function toFormValues(thread: ThreadView): ThreadFormValues {
  return { categoryId: thread.category.id, title: thread.title, bodyHtml: thread.bodyHtml };
}
