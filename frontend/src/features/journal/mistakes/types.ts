import type { components } from '../../../shared/types/api';

/** A Mistake as its owner sees it (`listMyMistakes`), with the number of their Trades that have it. */
export type Mistake = components['schemas']['MistakeView'];
export type MistakeGroup = Mistake['group'];
export type CreateMistakeRequest = components['schemas']['CreateMistakeRequest'];
export type UpdateMistakeRequest = components['schemas']['UpdateMistakeRequest'];
export type MergeResult = components['schemas']['MergeResult'];
/** One Mistake marked on a Trade (`listTradeMistakes`) with its estimated cost in R. */
export type TradeMistake = components['schemas']['TradeMistakeView'];
export type ReplaceTradeMistakesRequest = components['schemas']['ReplaceTradeMistakesRequest'];

/** The four groups in the API's order, with their labels. */
export const MISTAKE_GROUPS: readonly { value: MistakeGroup; label: string }[] = [
  { value: 'PLAN', label: 'Plan' },
  { value: 'EXECUTION', label: 'Execution' },
  { value: 'RISK', label: 'Risk' },
  { value: 'PSYCHOLOGY', label: 'Psychology' },
];

export const GROUP_LABELS: Record<MistakeGroup, string> = {
  PLAN: 'Plan',
  EXECUTION: 'Execution',
  RISK: 'Risk',
  PSYCHOLOGY: 'Psychology',
};
