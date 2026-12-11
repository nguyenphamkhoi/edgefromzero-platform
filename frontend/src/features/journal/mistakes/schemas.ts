import { z } from 'zod';
import type { Mistake, MistakeGroup, ReplaceTradeMistakesRequest, TradeMistake, UpdateMistakeRequest } from './types';

/** The limits equal the API's (JRN-09 §3). */
export const LIMITS = { nameMin: 2, nameMax: 60, perTrade: 20, costMax: 100 } as const;

const GROUPS = ['PLAN', 'EXECUTION', 'RISK', 'PSYCHOLOGY'] as const satisfies readonly MistakeGroup[];

export const mistakeSchema = z.object({
  group: z.enum(GROUPS, { error: 'Choose a group.' }),
  name: z
    .string()
    .trim()
    .min(LIMITS.nameMin, `Use ${LIMITS.nameMin} to ${LIMITS.nameMax} characters.`)
    .max(LIMITS.nameMax, `Use ${LIMITS.nameMin} to ${LIMITS.nameMax} characters.`),
});

export type MistakeFormValues = z.input<typeof mistakeSchema>;
export type MistakeFormData = z.output<typeof mistakeSchema>;

/** The edit request that keeps everything of `mistake` but the given fields. */
export function toUpdateRequest(mistake: Mistake, change: Partial<UpdateMistakeRequest>): UpdateMistakeRequest {
  return { group: mistake.group, name: mistake.name, retired: mistake.retired, ...change };
}

/** `NUMERIC(10,4)` limited to 0–100: at most 3 digits before the dot and 4 after it. */
const COST = /^\d{1,3}(\.\d{1,4})?$/;
const COST_MESSAGE = `Enter 0 to ${LIMITS.costMax} R with at most 4 decimals, or leave it empty.`;

/** One chosen Mistake with its cost in R as typed (empty when not estimated). */
export const tradeMistakeChoiceSchema = z.object({
  mistakeId: z.string().min(1),
  costR: z
    .string()
    .trim()
    .refine((value) => value === '' || (COST.test(value) && Number(value) <= LIMITS.costMax), COST_MESSAGE),
});

/** The value of `TradeMistakesField`: at most 20 Mistakes, each once. */
export const tradeMistakesSchema = z
  .array(tradeMistakeChoiceSchema)
  .max(LIMITS.perTrade, `A trade can have at most ${LIMITS.perTrade} mistakes.`)
  .refine((items) => new Set(items.map((item) => item.mistakeId)).size === items.length, 'Mark each mistake once.');

export type TradeMistakeChoice = z.input<typeof tradeMistakeChoiceSchema>;

/** The field's value from the Trade's stored Mistakes. */
export function toChoices(stored: readonly TradeMistake[]): TradeMistakeChoice[] {
  return stored.map((item) => ({ mistakeId: item.mistakeId, costR: item.costR ?? '' }));
}

/** The replace request from the field's checked value; an empty cost is sent as null. */
export function toReplaceRequest(choices: readonly TradeMistakeChoice[]): ReplaceTradeMistakesRequest {
  return {
    items: choices.map((choice) => ({
      mistakeId: choice.mistakeId,
      costR: choice.costR.trim() === '' ? null : choice.costR.trim(),
    })),
  };
}

/** A Mistake the picker can offer. */
export type PickerMistake = Pick<Mistake, 'id' | 'group' | 'name' | 'retired'>;

/**
 * What the picker offers for a Trade: the active Mistakes, plus the retired ones the Trade already has (they stay on
 * it, but cannot be added anew once removed).
 */
export function pickerMistakes(active: readonly Mistake[], stored: readonly TradeMistake[]): PickerMistake[] {
  const known = new Set(active.map((mistake) => mistake.id));
  const kept = stored
    .filter((item) => !known.has(item.mistakeId))
    .map((item) => ({ id: item.mistakeId, group: item.group, name: item.name, retired: true }));
  return [...active.filter((mistake) => !mistake.retired), ...kept];
}

/** The targets a Mistake can be merged into: the member's active Mistakes other than the source (decision 21). */
export function mergeTargets(source: Mistake, mistakes: readonly Mistake[]): Mistake[] {
  return mistakes.filter((mistake) => mistake.id !== source.id && !mistake.retired);
}
