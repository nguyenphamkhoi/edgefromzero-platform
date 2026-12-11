import { Alert, Drawer, List, Space, Tag, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { RichTextView } from '../../../../shared/richtext/RichTextView';
import { replyPath, threadPath } from '../../../forum/threadRules';
import { useModerationQueueItem, type PendingDecision } from '../api';
import {
  REASON_LABELS,
  TARGET_TYPE_LABELS,
  type DecisionResult,
  type ModerationQueueDetail,
  type QueueTargetType,
  type ReportedTarget,
} from '../types';
import { PendingDecisionButtons } from './PendingDecisionButtons';
import { ReportDecisionPanel } from './ReportDecisionPanel';

interface QueueItemDrawerProps {
  targetType: QueueTargetType;
  targetId: string;
  onClose: () => void;
  onDecided: (result: DecisionResult) => void;
  /** FRM-14: after Approve or Reject of a post that waited for approval. */
  onPendingDecided: (decision: PendingDecision) => void;
}

const STATE_LABELS: Record<ReportedTarget['state'], string> = {
  VISIBLE: 'Visible',
  HIDDEN: 'Hidden',
  PENDING_APPROVAL: 'Waiting for approval',
  DELETED: 'Deleted',
  GONE: 'Gone',
};

/** The forum address of the reported content while it still exists (moderators also open hidden content). */
function contentPath(target: ReportedTarget): string | null {
  if (target.threadNumber == null || !target.threadSlug || target.state === 'GONE' || target.state === 'DELETED') {
    return null;
  }
  return target.replyNumber == null
    ? threadPath(target.threadNumber, target.threadSlug)
    : replyPath(target.threadNumber, target.threadSlug, target.replyNumber);
}

function TargetContent({ item }: { item: ModerationQueueDetail }) {
  const { target } = item;
  const path = contentPath(target);
  const heading =
    item.targetType === 'MEMBER'
      ? (target.authorDisplayName ?? 'Deleted account')
      : item.targetType === 'REPLY'
        ? `Reply #${target.replyNumber ?? '?'} in ${target.title ?? 'a thread'}`
        : (target.title ?? 'Thread');
  return (
    <section aria-label="Reported content">
      <Space wrap>
        <Tag>{TARGET_TYPE_LABELS[item.targetType]}</Tag>
        <Tag color={target.state === 'VISIBLE' ? 'green' : 'orange'}>{STATE_LABELS[target.state]}</Tag>
      </Space>
      <Typography.Title level={4} style={{ marginTop: 8 }}>
        {path ? <Link to={path}>{heading}</Link> : heading}
      </Typography.Title>
      <Typography.Paragraph type="secondary">
        {target.authorHandle ? (
          <>
            By <Link to={`/members/${target.authorHandle}`}>@{target.authorHandle}</Link>
          </>
        ) : (
          'No author (a system thread or a deleted account)'
        )}
        {target.createdAt && ` · ${new Date(target.createdAt).toLocaleString()}`}
      </Typography.Paragraph>
      {target.bodyHtml && <RichTextView html={target.bodyHtml} />}
    </section>
  );
}

function Reports({ item }: { item: ModerationQueueDetail }) {
  return (
    <section aria-label="Open reports">
      <Typography.Title level={5}>Open reports ({item.reports.length})</Typography.Title>
      <List
        dataSource={item.reports}
        rowKey="id"
        renderItem={(report) => (
          <List.Item>
            <Space orientation="vertical" size={2}>
              <Space wrap>
                <Tag>{REASON_LABELS[report.reason]}</Tag>
                <Typography.Text type="secondary">{new Date(report.createdAt).toLocaleString()}</Typography.Text>
                {report.hidTarget && <Tag color="orange">Hid the content</Tag>}
              </Space>
              {report.reporterHandle && <Typography.Text>Reported by @{report.reporterHandle}</Typography.Text>}
              {/* Plain text only: a report's text is never rendered as HTML. */}
              {report.text && (
                <Typography.Paragraph style={{ whiteSpace: 'pre-wrap' }}>{report.text}</Typography.Paragraph>
              )}
            </Space>
          </List.Item>
        )}
      />
    </section>
  );
}

/**
 * FRM-12: one queue item: the reported content, its open Reports and, with `FORUM_MODERATE`, the decision; FRM-14: a
 * post that waits for approval, with Approve and Reject.
 */
export function QueueItemDrawer({ targetType, targetId, onClose, onDecided, onPendingDecided }: QueueItemDrawerProps) {
  const { data, isPending, error } = useModerationQueueItem(targetType, targetId);
  return (
    <Drawer title="Reported content" open onClose={onClose} size="large" destroyOnHidden>
      {isPending ? (
        <PageSpinner />
      ) : error || !data ? (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={
            error instanceof ApiError && error.status === 404
              ? 'This item is no longer in the queue.'
              : error instanceof ApiError
                ? error.message
                : errorMessage(undefined)
          }
        />
      ) : data.kind === 'PENDING_APPROVAL' ? (
        <Space orientation="vertical" size="large" style={{ width: '100%' }}>
          <TargetContent item={data} />
          <Can perm="FORUM_MODERATE">
            <section aria-label="Approval">
              <Typography.Title level={5}>Waiting for approval</Typography.Title>
              <Typography.Paragraph type="secondary">
                A new member posted this with a link; nobody else sees it until it is approved.
              </Typography.Paragraph>
              <PendingDecisionButtons
                targetType={targetType}
                targetId={targetId}
                label="this post"
                onDecided={onPendingDecided}
              />
            </section>
          </Can>
        </Space>
      ) : (
        <Space orientation="vertical" size="large" style={{ width: '100%' }}>
          <TargetContent item={data} />
          <Reports item={data} />
          <Can perm="FORUM_MODERATE">
            <ReportDecisionPanel item={data} onDecided={onDecided} />
          </Can>
        </Space>
      )}
    </Drawer>
  );
}
