import { z } from 'zod';
import type { ChecklistAnswer, Emotion, PlanFieldsRequest, SaveTradePlanRequest, TradePlan } from './types';

/** The limits equal the API's (JRN-05 §3). */
export const PLAN_LIMITS = { textMax: 2000, confluencesMax: 20, confluenceMax: 100 } as const;

const text = (label: string) =>
  z
    .string()
    .refine(
      (value) => value.trim().length <= PLAN_LIMITS.textMax,
      `${label} is at most ${PLAN_LIMITS.textMax} characters.`,
    );

const scale = z.number().int().min(1).max(5).nullable();

export const planSchema = z
  .object({
    thesis: text('The thesis'),
    confluences: z
      .array(z.string())
      .max(PLAN_LIMITS.confluencesMax, `Choose at most ${PLAN_LIMITS.confluencesMax} confluences.`)
      .refine(
        (items) => items.every((item) => item.trim().length >= 1 && item.trim().length <= PLAN_LIMITS.confluenceMax),
        `A confluence is 1 to ${PLAN_LIMITS.confluenceMax} characters.`,
      ),
    htfContext: text('The higher-timeframe context'),
    rationale: text('The rationale'),
    invalidation: text('The invalidation'),
    confidence: scale,
    emotionsBefore: z.array(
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
    emotionBeforeIntensity: scale,
    checklist: z.array(z.object({ itemKey: z.string(), itemText: z.string(), answer: z.enum(['YES', 'NO', 'NA']) })),
  })
  .superRefine((values, ctx) => {
    if (values.emotionsBefore.length > 0 && values.emotionBeforeIntensity === null) {
      ctx.addIssue({
        code: 'custom',
        path: ['emotionBeforeIntensity'],
        message: 'Choose how strong the feeling was, from 1 to 5.',
      });
    }
  });

export type PlanFormValues = z.input<typeof planSchema>;
export type PlanField = keyof PlanFormValues;
/** One message per field, as the plan's fields show them. */
export type PlanErrors = Partial<Record<PlanField, string>>;

export function emptyPlan(): PlanFormValues {
  return {
    thesis: '',
    confluences: [],
    htfContext: '',
    rationale: '',
    invalidation: '',
    confidence: null,
    emotionsBefore: [],
    emotionBeforeIntensity: null,
    checklist: [],
  };
}

/** The form of a loaded Plan; the stored checklist answers are kept and sent back unchanged (JRN-12 edits them). */
export function toPlanFormValues(plan: TradePlan): PlanFormValues {
  return {
    thesis: plan.thesis ?? '',
    confluences: [...plan.confluences],
    htfContext: plan.htfContext ?? '',
    rationale: plan.rationale ?? '',
    invalidation: plan.invalidation ?? '',
    confidence: plan.confidence ?? null,
    emotionsBefore: [...plan.emotionsBefore],
    emotionBeforeIntensity: plan.emotionBeforeIntensity ?? null,
    checklist: plan.checklist.map((answer: ChecklistAnswer) => ({ ...answer })),
  };
}

/** A typed confluence list without repeats (case-insensitively, the first spelling kept), as the server keeps it. */
export function withoutRepeats(items: readonly string[]): string[] {
  const seen = new Set<string>();
  const kept: string[] = [];
  for (const item of items) {
    const clean = item.trim();
    const key = clean.toLowerCase();
    if (clean !== '' && !seen.has(key)) {
      seen.add(key);
      kept.push(clean);
    }
  }
  return kept;
}

const orNull = (value: string) => (value.trim() === '' ? null : value.trim());

/** The Plan's fields as the API takes them; the intensity only with an emotion. */
export function toPlanFields(values: PlanFormValues): PlanFieldsRequest {
  return {
    thesis: orNull(values.thesis),
    confluences: withoutRepeats(values.confluences),
    htfContext: orNull(values.htfContext),
    rationale: orNull(values.rationale),
    invalidation: orNull(values.invalidation),
    confidence: values.confidence,
    emotionsBefore: [...values.emotionsBefore] as Emotion[],
    emotionBeforeIntensity: values.emotionsBefore.length > 0 ? values.emotionBeforeIntensity : null,
    checklist: values.checklist.map(({ itemKey, itemText, answer }) => ({ itemKey, itemText, answer })),
  };
}

export function toSaveRequest(values: PlanFormValues, setupId: string): SaveTradePlanRequest {
  return { ...toPlanFields(values), setupId: setupId === '' ? null : setupId };
}

/** True when nothing of the Plan is written (a new Trade then sends no `plan`). */
export function isEmptyPlan(values: PlanFormValues): boolean {
  const fields = toPlanFields(values);
  return (
    fields.thesis === null &&
    fields.htfContext === null &&
    fields.rationale === null &&
    fields.invalidation === null &&
    fields.confidence === null &&
    fields.confluences.length === 0 &&
    fields.emotionsBefore.length === 0 &&
    fields.checklist.length === 0
  );
}

/** The plan's field errors of a failed parse, one message per field. */
export function planErrorsOf(values: PlanFormValues): PlanErrors {
  const result = planSchema.safeParse(values);
  const errors: PlanErrors = {};
  if (!result.success) {
    for (const issue of result.error.issues) {
      const field = issue.path[0] as PlanField | undefined;
      if (field && errors[field] === undefined) errors[field] = issue.message;
    }
  }
  return errors;
}

/** The API's field names (`plan.thesis` on a new Trade, `thesis` on the Plan) as the form's. */
export function planFieldOf(serverField: string): PlanField | undefined {
  const name = serverField.replace(/^plan\./, '').split(/[.[]/)[0] ?? '';
  return (
    [
      'thesis',
      'confluences',
      'htfContext',
      'rationale',
      'invalidation',
      'confidence',
      'emotionsBefore',
      'emotionBeforeIntensity',
      'checklist',
    ] as const
  ).find((field) => field === name);
}
