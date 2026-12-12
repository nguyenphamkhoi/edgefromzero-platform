import { z } from 'zod';

export const rolesSchema = z.object({
  roles: z.array(z.string()).min(1, 'Choose at least one role.'),
});
export type RolesValues = z.infer<typeof rolesSchema>;

/** IDN-15: the manual trust level; level 3 is always locked. */
export const trustLevelSchema = z
  .object({ level: z.number().int().min(0).max(3), locked: z.boolean() })
  .refine((values) => values.level !== 3 || values.locked, {
    path: ['locked'],
    message: 'Trust level 3 is always locked.',
  });
export type TrustLevelValues = z.infer<typeof trustLevelSchema>;

export const sanctionSchema = z.object({
  reason: z
    .string()
    .trim()
    .min(3, 'Give a reason of at least 3 characters.')
    .max(500, 'The reason can have at most 500 characters.'),
  forever: z.boolean(),
  until: z.date().nullable(),
});
export type SanctionValues = z.infer<typeof sanctionSchema>;

const MAX_MUTE_MS = 365 * 24 * 60 * 60 * 1000;

/** A mute always needs an end date; a ban may be permanent. */
export function sanctionSchemaFor(kind: 'ban' | 'mute') {
  return sanctionSchema.superRefine((values, ctx) => {
    if (kind === 'mute' && (values.forever || !values.until)) {
      ctx.addIssue({ code: 'custom', path: ['until'], message: 'Choose an end date for the mute.' });
    }
    if (kind === 'ban' && !values.forever && !values.until) {
      ctx.addIssue({ code: 'custom', path: ['until'], message: 'Choose an end date or "Until further notice".' });
    }
    if (values.until && values.until.getTime() <= Date.now()) {
      ctx.addIssue({ code: 'custom', path: ['until'], message: 'The end date must be in the future.' });
    }
    if (kind === 'mute' && values.until && values.until.getTime() > Date.now() + MAX_MUTE_MS) {
      ctx.addIssue({ code: 'custom', path: ['until'], message: 'A mute can last at most one year.' });
    }
  });
}
