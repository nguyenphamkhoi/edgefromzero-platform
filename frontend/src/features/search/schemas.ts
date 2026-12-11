import { z } from 'zod';
import { MAX_QUERY, MIN_QUERY } from './types';

/** Mirrors the backend (CMS-09 §2): the query trimmed, 2 to 100 characters. */
export const searchSchema = z.object({
  q: z
    .string()
    .trim()
    .min(MIN_QUERY, `Type at least ${MIN_QUERY} characters.`)
    .max(MAX_QUERY, `Use at most ${MAX_QUERY} characters.`),
});

export type SearchFormValues = z.input<typeof searchSchema>;
export type SearchFormData = z.output<typeof searchSchema>;
