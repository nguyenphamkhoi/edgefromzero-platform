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
export type QueueReason = QueueReport['reason'];
export type QueueKind = ModerationQueueItem['kind'];
export type QueueSort = NonNullable<QueueQuery['sort']>;

/** ADM-04: the bulk dismissal of the open Reports of up to 50 targets; refused targets come back in `skipped`. */
export type DismissTarget = components['schemas']['DismissTarget'];
export type BulkDismissal = components['schemas']['BulkDismissal'];
export type SkippedTarget = components['schemas']['SkippedTarget'];
/** ADM-04: hidden threads and replies, newest hidden first; restored with FRM-08's endpoints. */
export type HiddenContentItem = components['schemas']['HiddenContentItem'];
export type HiddenContentPage = components['schemas']['HiddenContentPage'];
export type HiddenQuery = NonNullable<operations['listHiddenContent']['parameters']['query']>;
/** ADM-04 (identity): the active Mutes; lifted with IDN-16's endpoint. */
export type ActiveMute = components['schemas']['ActiveMute'];
export type ActiveMutePage = components['schemas']['ActiveMutePage'];
export type MuteQuery = NonNullable<operations['listActiveMutes']['parameters']['query']>;

export const QUEUE_PAGE_SIZE = 20;
export const HIDDEN_PAGE_SIZE = 20;
export const MUTES_PAGE_SIZE = 25;
/** The most targets one bulk dismissal takes (the server refuses more). */
export const MAX_BULK_DISMISS = 50;
/** The longest search text the hidden and muted lists take. */
export const MAX_SEARCH_LENGTH = 100;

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

export const KIND_LABELS: Record<QueueKind, string> = {
  REPORT: 'Reported',
  PENDING_APPROVAL: 'Waiting for approval',
};

export const SORT_LABELS: Record<QueueSort, string> = {
  oldest: 'Oldest first',
  mostReported: 'Most reported',
};

/** One target's key in a selection or a summary: `THREAD:<id>`. */
export function targetKey(target: DismissTarget): string {
  return `${target.targetType}:${target.targetId}`;
}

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
