import type { components, operations } from '../../../shared/types/api';

/** One issue with its send progress (`getNewsletterIssue`, `updateNewsletterIssue`, `startNewsletterSend`). */
export type NewsletterIssueView = components['schemas']['NewsletterIssueView'];
/** One row of the issues list and archive (`listNewsletterIssues`). */
export type NewsletterIssueListItem = components['schemas']['NewsletterIssueListItem'];
export type NewsletterIssuePage = components['schemas']['NewsletterIssuePage'];
/** The issue rendered as a Subscriber gets it (`previewNewsletterIssue`); nothing is sent. */
export type NewsletterIssuePreview = components['schemas']['NewsletterIssuePreview'];
export type CreateNewsletterIssueRequest = components['schemas']['CreateNewsletterIssueRequest'];
export type UpdateNewsletterIssueRequest = components['schemas']['UpdateNewsletterIssueRequest'];
export type NewsletterIssueQuery = NonNullable<operations['listNewsletterIssues']['parameters']['query']>;
export type IssueStatus = NewsletterIssueView['status'];
/** What a Kit import did, or would do on a dry run (`importKitSubscribers`, MIG-04); counts and line numbers only. */
export type KitImportResult = components['schemas']['KitImportResult'];
export type KitImportRefusedRow = components['schemas']['KitImportRefusedRow'];

export const ISSUE_STATUSES = ['DRAFT', 'SENDING', 'SENT'] as const satisfies readonly IssueStatus[];

export const STATUS_LABELS: Record<IssueStatus, string> = {
  DRAFT: 'Draft',
  SENDING: 'Sending',
  SENT: 'Sent',
};

export const STATUS_COLORS: Record<IssueStatus, string | undefined> = {
  DRAFT: undefined,
  SENDING: 'blue',
  SENT: 'green',
};

/** How often an issue that is `SENDING` is read again for its progress. */
export const PROGRESS_POLL_MS = 5000;

/** A time shown in the member's local time zone. */
export function localTime(iso: string): string {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
}
