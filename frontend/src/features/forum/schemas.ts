import { z } from 'zod';
import { MAX_THREAD_TAGS, type ForumTag, type ThreadView } from './types';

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
  /** FRM-02: the chosen Tags by slug (a thread carries slugs and names, not ids); `toTagIds` makes the request's ids. */
  tags: z.array(z.string()).max(MAX_THREAD_TAGS, `Choose at most ${MAX_THREAD_TAGS} tags.`).default([]),
});

export type ThreadFormValues = z.input<typeof threadSchema>;
export type ThreadFormData = z.output<typeof threadSchema>;

export function toFormValues(thread: ThreadView): ThreadFormValues {
  return {
    categoryId: thread.category.id,
    title: thread.title,
    bodyHtml: thread.bodyHtml,
    tags: thread.tags.map((tag) => tag.slug),
  };
}

/** The ids of the chosen Tags (FRM-02); a slug no longer on the list (a Tag deleted meanwhile) is dropped. */
export function toTagIds(slugs: string[], tags: ForumTag[]): string[] {
  return slugs.flatMap((slug) => tags.find((tag) => tag.slug === slug)?.id ?? []);
}

/** A reply's body (FRM-04): the composer and the edit dialog. */
export const replySchema = z.object({
  bodyHtml: z
    .string()
    .max(LIMITS.bodyMax, 'The reply is too long.')
    .refine((html) => textOf(html).length > 0, 'Write your reply.'),
});

export type ReplyFormValues = z.input<typeof replySchema>;
export type ReplyFormData = z.output<typeof replySchema>;
