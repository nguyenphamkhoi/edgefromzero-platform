import { z } from 'zod';
import type { NewsletterIssueView } from './types';

/** The limits equal the API's (NTF-07 §3): a one-line subject of 3 to 200 characters, a body of at most 200 kB. */
export const LIMITS = { subjectMin: 3, subjectMax: 200, body: 200_000 } as const;

export const issueSchema = z.object({
  subject: z
    .string()
    .trim()
    .min(LIMITS.subjectMin, `Use at least ${LIMITS.subjectMin} characters.`)
    .max(LIMITS.subjectMax, `Use at most ${LIMITS.subjectMax} characters.`)
    .refine((value) => !/[\r\n]/.test(value), 'Keep the subject on one line.'),
  bodyHtml: z.string().min(1, 'Write the body of the issue.').max(LIMITS.body, 'The body is too long. Shorten it.'),
});

export type IssueFormValues = z.input<typeof issueSchema>;
export type IssueFormData = z.output<typeof issueSchema>;

export const EMPTY_ISSUE: IssueFormValues = { subject: '', bodyHtml: '' };

export function toFormValues(issue: NewsletterIssueView): IssueFormValues {
  return { subject: issue.subject, bodyHtml: issue.bodyHtml };
}

/** The server's limit for a Kit export (MIG-04 §2): at most 10 MB. */
export const KIT_IMPORT_MAX_BYTES = 10 * 1024 * 1024;

/** The Kit import form: the CSV export (required, not empty, at most 10 MB) and "assume confirmed". */
export const kitImportSchema = z.object({
  file: z
    .custom<File | null>((value) => value === null || value instanceof File)
    .transform((file, context) => {
      if (!(file instanceof File)) {
        context.addIssue({ code: 'custom', message: 'Choose the Kit export (CSV).' });
        return z.NEVER;
      }
      if (file.size === 0) {
        context.addIssue({ code: 'custom', message: 'The file is empty.' });
        return z.NEVER;
      }
      if (file.size > KIT_IMPORT_MAX_BYTES) {
        context.addIssue({ code: 'custom', message: 'The file is larger than 10 MB.' });
        return z.NEVER;
      }
      return file;
    }),
  assumeConfirmed: z.boolean(),
});

export type KitImportFormValues = z.input<typeof kitImportSchema>;
export type KitImportFormData = z.output<typeof kitImportSchema>;
