import type { components } from '../../../shared/types/api';

/** The Pre-trade checklist (`getMyChecklist`): the Setup's Rules in order, then up to three "Avoid: <Mistake>" items. */
export type Checklist = components['schemas']['ChecklistView'];
export type ChecklistItem = components['schemas']['ChecklistItemView'];
/** One answer as a Plan keeps it: the item's key, its text when answered, and Yes / No / N/A. */
export type ChecklistAnswerValue = components['schemas']['ChecklistAnswerView'];
export type Answer = ChecklistAnswerValue['answer'];

export const ANSWERS: readonly Answer[] = ['YES', 'NO', 'NA'];
