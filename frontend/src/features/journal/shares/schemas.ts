import { z } from 'zod';
import type { TradePlan } from '../plan/types';
import type { TradeReview } from '../review/types';
import { MAX_SHARED_IMAGES, SHARE_FIELDS, type ShareField, type ShareTradeRequest } from './types';

/** What the owner ticks in the share dialog; the limits equal the API's (JRN-15 §2). */
export const shareSchema = z.object({
  fields: z.array(z.enum(SHARE_FIELDS as [ShareField, ...ShareField[]])),
  imageIds: z.array(z.string()).max(MAX_SHARED_IMAGES, `Choose at most ${MAX_SHARED_IMAGES.toString()} screenshots.`),
});

export type ShareFormValues = z.infer<typeof shareSchema>;

/** The texts that have content, in the post's order: only these get a checkbox. */
export function fieldsWithContent(plan: TradePlan | undefined, review: TradeReview | undefined): ShareField[] {
  const filled = (text: string | null | undefined) => (text ?? '').trim().length > 0;
  const content: Record<ShareField, boolean> = {
    THESIS: filled(plan?.thesis),
    CONFLUENCES: (plan?.confluences ?? []).some((item) => filled(item)),
    HTF_CONTEXT: filled(plan?.htfContext),
    INVALIDATION: filled(plan?.invalidation),
    WENT_WELL: filled(review?.wentWell),
    LESSON: filled(review?.lesson),
  };
  return SHARE_FIELDS.filter((field) => content[field]);
}

/** The request of the ticked values: the fields in the post's order, the images in the order shown. */
export function toShareRequest(values: ShareFormValues, imageOrder: readonly string[]): ShareTradeRequest {
  return {
    fields: SHARE_FIELDS.filter((field) => values.fields.includes(field)),
    imageIds: imageOrder.filter((id) => values.imageIds.includes(id)),
  };
}
