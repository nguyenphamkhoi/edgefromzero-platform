import { z } from 'zod';

/** The report text's limit equals the API's (FRM-12 §3): plain text, at most 500 characters, required for `OTHER`. */
export const REPORT_TEXT_MAX = 500;

/** The report dialog: a reason and an optional text, required when the reason is "Other"; empty means none. */
export const reportSchema = z
  .object({
    reason: z.enum(['SPAM', 'ABUSE', 'OFF_TOPIC', 'OTHER'], { message: 'Choose a reason.' }),
    text: z
      .string()
      .transform((value) => value.trim())
      .pipe(z.string().max(REPORT_TEXT_MAX, `Use at most ${REPORT_TEXT_MAX} characters.`)),
  })
  .superRefine((values, ctx) => {
    if (values.reason === 'OTHER' && values.text.length === 0) {
      ctx.addIssue({ code: 'custom', path: ['text'], message: 'Say what is wrong when the reason is "Other".' });
    }
  });

export type ReportFormValues = z.input<typeof reportSchema>;
export type ReportFormData = z.output<typeof reportSchema>;
