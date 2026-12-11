import { z } from 'zod';
import { toChoices, toReplaceRequest, tradeMistakesSchema } from '../mistakes/schemas';
import type { LessonPostChoice, PlanFollowed, SaveTradeReviewRequest, TradeReview } from './types';

/** The limits equal the API's (JRN-08 §3). */
export const REVIEW_LIMITS = { textMax: 2000 } as const;

const text = (label: string) =>
  z
    .string()
    .refine(
      (value) => value.trim().length <= REVIEW_LIMITS.textMax,
      `${label} is at most ${REVIEW_LIMITS.textMax} characters.`,
    );

const scale = z.number().int().min(1).max(5).nullable();

export const reviewSchema = z
  .object({
    planFollowed: z
      .enum(['YES', 'PARTLY', 'NO'])
      .nullable()
      .transform((value, ctx): PlanFollowed => {
        if (value === null) {
          ctx.addIssue({ code: 'custom', message: 'Choose whether you followed the plan.' });
          return z.NEVER;
        }
        return value;
      }),
    mistakes: tradeMistakesSchema,
    emotionsAfter: z.array(
      z.enum([
        'CALM',
        'CONFIDENT',
        'FOCUSED',
        'ANXIOUS',
        'FEARFUL',
        'GREEDY',
        'FOMO',
        'FRUSTRATED',
        'BORED',
        'TIRED',
        'EXCITED',
      ]),
    ),
    emotionAfterIntensity: scale,
    wentWell: text('What went well'),
    lesson: text('The lesson'),
    lessonPost: z.custom<LessonPostChoice>().nullable(),
  })
  .superRefine((values, ctx) => {
    if (values.emotionsAfter.length > 0 && values.emotionAfterIntensity === null) {
      ctx.addIssue({
        code: 'custom',
        path: ['emotionAfterIntensity'],
        message: 'Choose how strong the feeling was, from 1 to 5.',
      });
    }
  });

export type ReviewFormValues = z.input<typeof reviewSchema>;
export type ReviewFormData = z.output<typeof reviewSchema>;

/** The form's values from the stored Review (empty when none is written). */
export function toReviewFormValues(review: TradeReview): ReviewFormValues {
  const post = review.lessonPost;
  return {
    planFollowed: review.planFollowed ?? null,
    mistakes: toChoices(review.mistakes),
    emotionsAfter: [...review.emotionsAfter],
    emotionAfterIntensity: review.emotionAfterIntensity ?? null,
    wentWell: review.wentWell ?? '',
    lesson: review.lesson ?? '',
    // A Post no longer published is kept by its id (the API keeps a stored link) until the member removes it.
    lessonPost: post
      ? { id: post.id, slug: post.slug, title: post.title }
      : review.lessonPostId
        ? { id: review.lessonPostId }
        : null,
  };
}

/** The PUT body from the checked values; blank texts and the intensity without an emotion are sent as null. */
export function toSaveRequest(values: ReviewFormData): SaveTradeReviewRequest {
  const blank = (value: string) => (value.trim() === '' ? null : value.trim());
  return {
    planFollowed: values.planFollowed,
    mistakes: toReplaceRequest(values.mistakes).items,
    emotionsAfter: [...values.emotionsAfter],
    emotionAfterIntensity: values.emotionsAfter.length > 0 ? values.emotionAfterIntensity : null,
    wentWell: blank(values.wentWell),
    lesson: blank(values.lesson),
    lessonPostId: values.lessonPost?.id ?? null,
  };
}
