import { z } from 'zod';
import type { CreateSeriesRequest, EditSeriesRequest, SeriesDetail } from './types';

/** The limits equal the API's (CMS-04 §3). */
export const LIMITS = { title: 120, slug: 80, description: 500 } as const;

const SLUG = /^[a-z0-9]+(-[a-z0-9]+)*$/;

export const seriesSchema = z.object({
  title: z
    .string()
    .trim()
    .min(1, 'Enter a title.')
    .max(LIMITS.title, `Use at most ${LIMITS.title} characters.`)
    .regex(/[A-Za-z0-9]/, 'Use at least one letter or digit.'),
  slug: z
    .string()
    .trim()
    .max(LIMITS.slug, `Use at most ${LIMITS.slug} characters.`)
    .refine((value) => value === '' || SLUG.test(value), {
      message: 'Use lowercase letters and digits, words joined by single dashes.',
    }),
  description: z.string().trim().max(LIMITS.description, `Use at most ${LIMITS.description} characters.`),
  status: z.enum(['ongoing', 'completed']),
});

export type SeriesFormValues = z.input<typeof seriesSchema>;
export type SeriesFormData = z.output<typeof seriesSchema>;

export const EMPTY_SERIES: SeriesFormValues = { title: '', slug: '', description: '', status: 'ongoing' };

export function toFormValues(series: SeriesDetail): SeriesFormValues {
  return { title: series.title, slug: series.slug, description: series.description, status: series.status };
}

/** An empty slug is left out: the server takes the title's. */
export function toCreateRequest(values: SeriesFormData): CreateSeriesRequest {
  return {
    title: values.title,
    ...(values.slug === '' ? {} : { slug: values.slug }),
    description: values.description,
    status: values.status,
  };
}

/** The slug is not editable, so an edit never sends it. */
export function toEditRequest(values: SeriesFormData): EditSeriesRequest {
  return { title: values.title, description: values.description, status: values.status };
}
