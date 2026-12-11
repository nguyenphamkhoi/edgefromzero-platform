import type { components, operations } from '../../../shared/types/api';

/**
 * The Moderation queue (FRM-12): one item per reported target (`kind` `REPORT`) and, FRM-14, per thread or reply that
 * waits for approval (`kind` `PENDING_APPROVAL`: no reports, `firstReportedAt` is when it was posted), oldest first.
 */
export type ModerationQueuePage = components['schemas']['ModerationQueuePage'];
export type ModerationQueueItem = components['schemas']['ModerationQueueItem'];
/** An item opened: the reported content and its open Reports (reporters and texts only with `REPORT_READ`). */
export type ModerationQueueDetail = components['schemas']['ModerationQueueDetail'];
export type ReportedTarget = components['schemas']['ReportedTarget'];
export type QueueReport = components['schemas']['ReportView'];
export type DecideReportsRequest = components['schemas']['DecideReportsRequest'];
export type DecisionResult = components['schemas']['DecisionResult'];
export type QueueQuery = NonNullable<operations['listModerationQueue']['parameters']['query']>;
export type QueueTargetType = ModerationQueueItem['targetType'];
export type ReportDecisionValue = DecideReportsRequest['decision'];

export const QUEUE_PAGE_SIZE = 20;

export const TARGET_TYPE_LABELS: Record<QueueTargetType, string> = {
  THREAD: 'Thread',
  REPLY: 'Reply',
  MEMBER: 'Member',
};

export const REASON_LABELS: Record<QueueReport['reason'], string> = {
  SPAM: 'Spam',
  ABUSE: 'Abuse',
  OFF_TOPIC: 'Off-topic',
  OTHER: 'Other',
};

/** `?target=THREAD:<id>` (the notification link) to the item it names; null when it names none. */
export function parseTarget(value: string | null): { targetType: QueueTargetType; targetId: string } | null {
  const match = value ? /^(THREAD|REPLY|MEMBER):(.+)$/.exec(value) : null;
  return match ? { targetType: match[1] as QueueTargetType, targetId: match[2] as string } : null;
}

/** The notice after Approve or Reject of a post that waited for approval (FRM-14). */
export const PENDING_DECIDED: Record<'approve' | 'reject', string> = {
  approve: 'Post approved: everyone can see it now.',
  reject: 'Post rejected and deleted.',
};
