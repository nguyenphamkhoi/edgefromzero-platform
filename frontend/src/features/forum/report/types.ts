import type { components } from '../../../shared/types/api';

/** `POST /api/v1/forum/reports` (`reportContent`, FRM-12). */
export type ReportContentRequest = components['schemas']['ReportContentRequest'];
export type FiledReport = components['schemas']['FiledReport'];
export type ReportTargetType = ReportContentRequest['targetType'];
export type ReportReason = ReportContentRequest['reason'];

/** The reasons in the order the dialog lists them, with their labels. */
export const REPORT_REASONS: readonly { value: ReportReason; label: string }[] = [
  { value: 'SPAM', label: 'Spam' },
  { value: 'ABUSE', label: 'Abuse' },
  { value: 'OFF_TOPIC', label: 'Off-topic' },
  { value: 'OTHER', label: 'Other' },
];
