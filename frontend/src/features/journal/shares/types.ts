import type { components } from '../../../shared/types/api';

/** A Shared trade as its owner reads it (`listMyShares`, `shareTrade`, `unshareTrade`). */
export type TradeShare = components['schemas']['TradeShareView'];
export type TradeSharePage = components['schemas']['TradeSharePage'];
/** The exact post a share would create (`previewTradeShare`). */
export type TradeSharePreview = components['schemas']['TradeSharePreview'];
export type ShareTradeRequest = components['schemas']['ShareTradeRequest'];
/** A text of the Plan or Review that can be ticked. */
export type ShareField = ShareTradeRequest['fields'][number];

/** The texts in the order the post shows them, with their headings. */
export const SHARE_FIELDS: readonly ShareField[] = [
  'THESIS',
  'CONFLUENCES',
  'HTF_CONTEXT',
  'INVALIDATION',
  'WENT_WELL',
  'LESSON',
];

export const SHARE_FIELD_LABELS: Record<ShareField, string> = {
  THESIS: 'Thesis',
  CONFLUENCES: 'Confluences',
  HTF_CONTEXT: 'Higher-timeframe context',
  INVALIDATION: 'Invalidation',
  WENT_WELL: 'What went well',
  LESSON: 'Lesson',
};

/** The most images a Shared trade carries (JRN-15 §3). */
export const MAX_SHARED_IMAGES = 6;

/** The forum address of a Shared trade's Thread. */
export function threadPath(thread: NonNullable<TradeShare['thread']>): string {
  return `/forum/t/${thread.number.toString()}/${thread.slug}`;
}
