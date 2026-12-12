import { z } from 'zod';
import { TIMEFRAMES, type CreateSetupRequest, type Setup, type Timeframe, type UpdateSetupRequest } from './types';

/** The limits equal the API's (JRN-04 §3, decision 18). */
export const LIMITS = {
  nameMax: 60,
  descriptionMax: 2000,
  rulesMax: 20,
  ruleMax: 200,
  confluencesMax: 20,
  confluenceMax: 100,
} as const;

const item = (max: number) =>
  z.string().trim().min(1, 'Enter some text or remove this item.').max(max, `Use at most ${max} characters.`);

export const setupSchema = z.object({
  name: z.string().trim().min(1, 'Enter a name.').max(LIMITS.nameMax, `Use at most ${LIMITS.nameMax} characters.`),
  description: z.string().trim().max(LIMITS.descriptionMax, `Use at most ${LIMITS.descriptionMax} characters.`),
  timeframes: z
    .array(z.enum(TIMEFRAMES as [Timeframe, ...Timeframe[]]))
    .min(1, 'Choose at least one timeframe.')
    .refine((values) => new Set(values).size === values.length, 'Choose each timeframe once.'),
  rules: z.array(item(LIMITS.ruleMax)).max(LIMITS.rulesMax, `Keep at most ${LIMITS.rulesMax} rules.`),
  confluences: z
    .array(item(LIMITS.confluenceMax))
    .max(LIMITS.confluencesMax, `Keep at most ${LIMITS.confluencesMax} confluences.`),
});

export type SetupFormValues = z.input<typeof setupSchema>;
export type SetupFormData = z.output<typeof setupSchema>;

export const EMPTY_SETUP: SetupFormValues = { name: '', description: '', timeframes: [], rules: [], confluences: [] };

export function toFormValues(setup: Setup): SetupFormValues {
  return {
    name: setup.name,
    description: setup.description ?? '',
    timeframes: [...setup.timeframes],
    rules: [...setup.rules],
    confluences: [...setup.confluences],
  };
}

/** A blank description is `null`; timeframes go shortest first; rules and confluences keep their order. */
export function toRequest(values: SetupFormData): CreateSetupRequest {
  return {
    name: values.name,
    description: values.description === '' ? null : values.description,
    timeframes: TIMEFRAMES.filter((timeframe) => values.timeframes.includes(timeframe)),
    rules: values.rules,
    confluences: values.confluences,
  };
}

/** The edit of a loaded Setup: its fields as they are, `active` as given, and the loaded `version`. */
export function toUpdateRequest(setup: Setup, active: boolean): UpdateSetupRequest {
  return {
    name: setup.name,
    description: setup.description ?? null,
    timeframes: setup.timeframes,
    rules: setup.rules,
    confluences: setup.confluences,
    active,
    version: setup.version,
  };
}

/** `items` with the item at `from` moved to `to`; the same list when either is out of range. */
export function moveItem<T>(items: readonly T[], from: number, to: number): T[] {
  if (from < 0 || from >= items.length || to < 0 || to >= items.length) return [...items];
  const next = [...items];
  const [moved] = next.splice(from, 1);
  next.splice(to, 0, moved as T);
  return next;
}
