import { z } from 'zod';
import type { SitePageView } from './types';

/** The limits equal the API's (CMS-18 §3). */
export const LIMITS = { title: 100, body: 300_000 } as const;

export const sitePageSchema = z.object({
  title: z.string().trim().min(1, 'Enter a title.').max(LIMITS.title, `Use at most ${LIMITS.title} characters.`),
  bodyHtml: z.string().max(LIMITS.body, 'The text is too long. Shorten it.'),
});

export type SitePageFormValues = z.input<typeof sitePageSchema>;
export type SitePageFormData = z.output<typeof sitePageSchema>;

export function toFormValues(page: SitePageView): SitePageFormValues {
  return { title: page.title, bodyHtml: page.bodyHtml };
}
