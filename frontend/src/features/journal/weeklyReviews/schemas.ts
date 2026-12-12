import { z } from 'zod';
import type { UpdateWeeklyReviewRequest, WeeklyReview } from './types';

/** The limits equal the API's (JRN-11 §3): plain text, at most 4 000 characters each after trimming. */
export const LIMITS = { textMax: 4000 } as const;

/** An ISO week as the API writes it: `2026-W50` (weeks 01 to 53; the server checks that the year has the week). */
export const ISO_WEEK = /^\d{4}-W(0[1-9]|[1-4]\d|5[0-3])$/;

const text = z.string().trim().max(LIMITS.textMax, `Use at most ${LIMITS.textMax} characters.`);

export const notesSchema = z.object({ notes: text, focusNextWeek: text });

export type NotesFormValues = z.input<typeof notesSchema>;
export type NotesFormData = z.output<typeof notesSchema>;

export const pastWeekSchema = z.object({
  isoWeek: z.string().trim().regex(ISO_WEEK, 'Enter a week such as 2026-W50.'),
});

export type PastWeekFormValues = z.input<typeof pastWeekSchema>;

export function toNotesFormValues(review: WeeklyReview): NotesFormValues {
  return { notes: review.notes ?? '', focusNextWeek: review.focusNextWeek ?? '' };
}

/** The PUT body: trimmed texts (blank is none), the completion and the loaded version. */
export function toUpdateRequest(values: NotesFormData, completed: boolean, version: number): UpdateWeeklyReviewRequest {
  return {
    notes: values.notes === '' ? null : values.notes,
    focusNextWeek: values.focusNextWeek === '' ? null : values.focusNextWeek,
    completed,
    version,
  };
}
