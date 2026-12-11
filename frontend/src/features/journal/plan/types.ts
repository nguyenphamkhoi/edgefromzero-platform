import type { components } from '../../../shared/types/api';

/** The Plan of a Trade (`getTradePlan`): every field empty when none is written; `setupId` is the Trade's Setup. */
export type TradePlan = components['schemas']['TradePlanView'];
export type SaveTradePlanRequest = components['schemas']['SaveTradePlanRequest'];
/** The Plan's fields without its Setup: the optional `plan` of a Trade created by hand. */
export type PlanFieldsRequest = components['schemas']['PlanFieldsRequest'];
export type ChecklistAnswer = components['schemas']['ChecklistAnswerView'];
export type Emotion = TradePlan['emotionsBefore'][number];

/** The fixed list of decision 17, in display order. */
export const EMOTIONS: readonly Emotion[] = [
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
];

export const EMOTION_LABELS: Record<Emotion, string> = {
  CALM: 'Calm',
  CONFIDENT: 'Confident',
  FOCUSED: 'Focused',
  ANXIOUS: 'Anxious',
  FEARFUL: 'Fearful',
  GREEDY: 'Greedy',
  FOMO: 'FOMO',
  FRUSTRATED: 'Frustrated',
  BORED: 'Bored',
  TIRED: 'Tired',
  EXCITED: 'Excited',
};

export const ANSWER_LABELS: Record<ChecklistAnswer['answer'], string> = { YES: 'Yes', NO: 'No', NA: 'N/A' };
