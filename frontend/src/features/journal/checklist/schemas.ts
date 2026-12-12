import type { Answer, ChecklistAnswerValue, ChecklistItem } from './types';

const RULE_PREFIX = 'rule:';

/** A plan keeps at most 40 checklist answers (JRN-05, `400 VALIDATION_FAILED` beyond). */
export const MAX_ANSWERS = 40;

/**
 * The answers that belong with `setupId` (`''`: none): every "avoid" answer, and the Rule answers of that Setup only.
 * The Rule answers of a Setup chosen before stay in the form (they come back when it is chosen again) but are not sent.
 */
export function answersForSetup(answers: readonly ChecklistAnswerValue[], setupId: string): ChecklistAnswerValue[] {
  const own = `${RULE_PREFIX}${setupId}:`;
  return answers.filter((answer) => !answer.itemKey.startsWith(RULE_PREFIX) || answer.itemKey.startsWith(own));
}

/**
 * The answers after `item` is answered (`null`: the answer cleared). An answer takes the item's current text; the
 * answers come in the items' order, then the earlier answers whose item is no longer listed, cut at `MAX_ANSWERS` (the
 * last earlier answers go first, so a plan saved many times stays within the limit).
 */
export function withAnswer(
  answers: readonly ChecklistAnswerValue[],
  items: readonly ChecklistItem[],
  item: ChecklistItem,
  answer: Answer | null,
): ChecklistAnswerValue[] {
  const byKey = new Map(answers.map((stored) => [stored.itemKey, stored]));
  if (answer === null) byKey.delete(item.itemKey);
  else byKey.set(item.itemKey, { itemKey: item.itemKey, itemText: item.text, answer });
  const listed = new Set(items.map((listedItem) => listedItem.itemKey));
  return [
    ...items.flatMap((listedItem) => {
      const stored = byKey.get(listedItem.itemKey);
      return stored ? [stored] : [];
    }),
    ...answers.filter((stored) => !listed.has(stored.itemKey)),
  ].slice(0, MAX_ANSWERS);
}
