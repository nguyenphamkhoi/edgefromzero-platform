import { z } from 'zod';
import type { AdminCategory, CreateCategoryRequest } from './types';

/** The limits equal the API's (FRM-01 §3). */
export const LIMITS = { nameMin: 2, nameMax: 50, slugMin: 2, slugMax: 40, description: 300, position: 9999 } as const;

const SLUG = /^[a-z0-9]+(-[a-z0-9]+)*$/;
const COLOUR = /^#[0-9a-fA-F]{6}$/;

export const categorySchema = z.object({
  name: z
    .string()
    .trim()
    .min(LIMITS.nameMin, `Use at least ${LIMITS.nameMin} characters.`)
    .max(LIMITS.nameMax, `Use at most ${LIMITS.nameMax} characters.`),
  slug: z
    .string()
    .trim()
    .min(LIMITS.slugMin, `Use at least ${LIMITS.slugMin} characters.`)
    .max(LIMITS.slugMax, `Use at most ${LIMITS.slugMax} characters.`)
    .regex(SLUG, 'Use lowercase letters and digits, words joined by single dashes.'),
  description: z.string().trim().max(LIMITS.description, `Use at most ${LIMITS.description} characters.`),
  position: z
    .number({ error: 'Enter a number from 0 to 9999.' })
    .int('Enter a whole number.')
    .min(0, 'Enter a number from 0 to 9999.')
    .max(LIMITS.position, 'Enter a number from 0 to 9999.'),
  colour: z.string().trim().regex(COLOUR, 'Enter a colour as #rrggbb.'),
  whoCanStart: z.enum(['EVERYONE', 'STAFF']),
  qaMode: z.boolean(),
});

export type CategoryFormValues = z.input<typeof categorySchema>;
export type CategoryFormData = z.output<typeof categorySchema>;

export const EMPTY_CATEGORY: CategoryFormValues = {
  name: '',
  slug: '',
  description: '',
  position: 0,
  colour: '#2563eb',
  whoCanStart: 'EVERYONE',
  qaMode: false,
};

export function toFormValues(category: AdminCategory): CategoryFormValues {
  return {
    name: category.name,
    slug: category.slug,
    description: category.description ?? '',
    position: category.position,
    colour: category.colour,
    whoCanStart: category.whoCanStart,
    qaMode: category.qaMode,
  };
}

/** A blank description is `null`. */
export function toRequest(values: CategoryFormData): CreateCategoryRequest {
  return {
    name: values.name,
    slug: values.slug,
    description: values.description === '' ? null : values.description,
    position: values.position,
    colour: values.colour.toLowerCase(),
    whoCanStart: values.whoCanStart,
    qaMode: values.qaMode,
  };
}
