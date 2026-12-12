import { z } from 'zod';
import type { EmailTemplateView } from './types';

/** The limits equal the API's `TemplateCheck` (NTF-08 §3): a one-line subject of 200 characters, bodies of 100 kB. */
export const LIMITS = { subject: 200, body: 100_000 } as const;

export const emailTemplateSchema = z.object({
  subject: z
    .string()
    .trim()
    .min(1, 'Enter a subject.')
    .max(LIMITS.subject, `Use at most ${LIMITS.subject} characters.`)
    .refine((value) => !/[\r\n]/.test(value), 'Keep the subject on one line.'),
  bodyHtml: z.string().max(LIMITS.body, 'The HTML body is too long. Shorten it.'),
  bodyText: z.string().max(LIMITS.body, 'The text body is too long. Shorten it.'),
});

export type EmailTemplateFormValues = z.input<typeof emailTemplateSchema>;
export type EmailTemplateFormData = z.output<typeof emailTemplateSchema>;

export function toFormValues(template: EmailTemplateView): EmailTemplateFormValues {
  return { subject: template.subject, bodyHtml: template.bodyHtml, bodyText: template.bodyText };
}

/** The placeholder the Insert button puts at the caret: a Thymeleaf inline expression of a declared variable. */
export function placeholder(variable: string): string {
  return `[[\${${variable}}]]`;
}
