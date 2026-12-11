import { z } from 'zod';
import { parseYouTubeId, YOUTUBE_ID } from '../../../shared/richtext/youtube';
import { POST_KINDS, type CreatePostRequest, type PostView } from './types';

/** The limits equal the API's (CMS-01 §3). */
export const LIMITS = {
  title: 70,
  excerptMin: 50,
  excerptMax: 160,
  errorText: 200,
  topics: 5,
  topic: 50,
  coverAlt: 200,
  repoRef: 100,
  body: 300_000,
} as const;

const REPO_REF = /^[A-Za-z0-9._/-]+$/;

export const postSchema = z
  .object({
    title: z.string().trim().min(1, 'Enter a title.').max(LIMITS.title, `Use at most ${LIMITS.title} characters.`),
    excerpt: z
      .string()
      .trim()
      .min(LIMITS.excerptMin, `Use at least ${LIMITS.excerptMin} characters.`)
      .max(LIMITS.excerptMax, `Use at most ${LIMITS.excerptMax} characters.`),
    kind: z.enum(POST_KINDS),
    errorText: z.string().trim().max(LIMITS.errorText, `Use at most ${LIMITS.errorText} characters.`),
    topics: z
      .array(
        z
          .string()
          .trim()
          .max(LIMITS.topic, `A topic can have at most ${LIMITS.topic} characters.`)
          .regex(/[A-Za-z0-9]/, 'A topic needs at least one letter or digit.'),
      )
      .min(1, 'Add at least one topic.')
      .max(LIMITS.topics, `Use at most ${LIMITS.topics} topics.`),
    coverKey: z.string(),
    coverAlt: z.string().trim().max(LIMITS.coverAlt, `Use at most ${LIMITS.coverAlt} characters.`),
    youtubeId: z
      .string()
      .trim()
      .transform((value) => parseYouTubeId(value) ?? value)
      .refine((value) => value === '' || YOUTUBE_ID.test(value), 'Enter a YouTube link or its 11-character video id.'),
    repoRef: z
      .string()
      .trim()
      .max(LIMITS.repoRef, `Use at most ${LIMITS.repoRef} characters.`)
      .refine((value) => value === '' || REPO_REF.test(value), 'Use letters, digits and . _ / - only.'),
    bodyHtml: z.string().max(LIMITS.body, 'The body is too long. Split the post or shorten it.'),
  })
  .superRefine((values, ctx) => {
    if (values.kind === 'gotcha' && values.errorText === '') {
      ctx.addIssue({ code: 'custom', path: ['errorText'], message: 'A gotcha needs the error text.' });
    }
    if (values.coverKey !== '' && values.coverAlt === '') {
      ctx.addIssue({ code: 'custom', path: ['coverAlt'], message: 'Describe the cover image.' });
    }
  });

export type PostFormValues = z.input<typeof postSchema>;
export type PostFormData = z.output<typeof postSchema>;

export const EMPTY_POST: PostFormValues = {
  title: '',
  excerpt: '',
  kind: 'article',
  errorText: '',
  topics: [],
  coverKey: '',
  coverAlt: '',
  youtubeId: '',
  repoRef: '',
  bodyHtml: '',
};

export function toFormValues(post: PostView): PostFormValues {
  return {
    title: post.title,
    excerpt: post.excerpt,
    kind: post.kind,
    errorText: post.errorText ?? '',
    topics: post.topics.map((topic) => topic.name),
    coverKey: post.coverKey ?? '',
    coverAlt: post.coverAlt ?? '',
    youtubeId: post.youtubeId ?? '',
    repoRef: post.repoRef ?? '',
    bodyHtml: post.bodyHtml,
  };
}

const orNull = (value: string): string | null => (value === '' ? null : value);

/** A blank optional field is `null`; the error text goes only with a gotcha, the alt text only with a cover. */
export function toRequest(values: PostFormData): CreatePostRequest {
  return {
    title: values.title,
    excerpt: values.excerpt,
    kind: values.kind,
    errorText: values.kind === 'gotcha' ? orNull(values.errorText) : null,
    bodyHtml: values.bodyHtml,
    topics: values.topics,
    coverKey: orNull(values.coverKey),
    coverAlt: values.coverKey === '' ? null : orNull(values.coverAlt),
    youtubeId: orNull(values.youtubeId),
    repoRef: orNull(values.repoRef),
  };
}

/** The Review comment of a send back (CMS-02 §2): 1 to 1000 characters, not blank. */
export const COMMENT_MAX = 1000;

export const sendBackSchema = z.object({
  comment: z
    .string()
    .trim()
    .min(1, 'Write what the author should change.')
    .max(COMMENT_MAX, `Use at most ${COMMENT_MAX} characters.`),
});
export type SendBackValues = z.input<typeof sendBackSchema>;

/** Approve at a time: picked in the member's local time, sent as UTC; it must be in the future. */
export const approveAtSchema = z.object({ publishAt: z.date().nullable() }).superRefine((values, ctx) => {
  if (!values.publishAt) {
    ctx.addIssue({ code: 'custom', path: ['publishAt'], message: 'Choose when the post goes live.' });
  } else if (values.publishAt.getTime() <= Date.now()) {
    ctx.addIssue({ code: 'custom', path: ['publishAt'], message: 'The time must be in the future.' });
  }
});
export type ApproveAtValues = z.input<typeof approveAtSchema>;

/** CMS-07: the cover picker's choice: an uploaded image and its alt text (1 to 200 characters, asked in the dialog). */
export const coverSchema = z.object({
  key: z.string().min(1, 'Choose or upload an image.'),
  alt: z
    .string()
    .trim()
    .min(1, 'Describe the cover image.')
    .max(LIMITS.coverAlt, `Use at most ${LIMITS.coverAlt} characters.`),
});
export type CoverValues = z.input<typeof coverSchema>;
export type CoverData = z.output<typeof coverSchema>;
