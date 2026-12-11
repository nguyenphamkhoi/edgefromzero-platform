import { z } from 'zod';

/** The limits equal the API's (FRM-02 §3). */
export const LIMITS = { nameMin: 2, nameMax: 30 } as const;

/** A Tag's name: trimmed, runs of white space made one space, 2 to 30 characters (the server checks again). */
export const tagSchema = z.object({
  name: z
    .string()
    .transform((value) => value.trim().replace(/\s+/g, ' '))
    .pipe(
      z
        .string()
        .min(LIMITS.nameMin, `Use at least ${LIMITS.nameMin} characters.`)
        .max(LIMITS.nameMax, `Use at most ${LIMITS.nameMax} characters.`)
        .regex(/[A-Za-z0-9]/, 'Use at least one letter or digit.'),
    ),
});

export type TagFormValues = z.input<typeof tagSchema>;
export type TagFormData = z.output<typeof tagSchema>;

/**
 * The slug the server makes from a name (FRM-02 §3): lower case, runs outside `[a-z0-9]` become `-`, trimmed, at most
 * 30 characters. Shown as a preview only; the server's slug is the one kept.
 */
export function slugOf(name: string): string {
  return name
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, LIMITS.nameMax)
    .replace(/-+$/, '');
}
