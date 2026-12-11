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
