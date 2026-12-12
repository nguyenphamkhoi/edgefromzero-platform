import { z } from 'zod';

/** The hide reason's limits equal the API's (FRM-08 §2): optional, 3–300 characters once trimmed. */
export const REASON_LIMITS = { min: 3, max: 300 } as const;

/** The move dialog: the target Category. */
export const moveSchema = z.object({
  categoryId: z.string().min(1, 'Choose a category.'),
});

export type MoveFormValues = z.input<typeof moveSchema>;
export type MoveFormData = z.output<typeof moveSchema>;

/** The hide dialog: an optional reason, shown to staff only; empty means none. */
export const hideSchema = z.object({
  reason: z
    .string()
    .transform((value) => value.trim())
    .pipe(
      z
        .string()
        .max(REASON_LIMITS.max, `Use at most ${REASON_LIMITS.max} characters.`)
        .refine(
          (value) => value.length === 0 || value.length >= REASON_LIMITS.min,
          `Use at least ${REASON_LIMITS.min} characters, or leave the reason empty.`,
        ),
    ),
});

export type HideFormValues = z.input<typeof hideSchema>;
export type HideFormData = z.output<typeof hideSchema>;
