import { Alert, Button, Popconfirm, Space } from 'antd';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useDecidePendingPost, type PendingDecision } from '../api';
import type { QueueTargetType } from '../types';

interface PendingDecisionButtonsProps {
  targetType: QueueTargetType;
  targetId: string;
  /** Names the post in the buttons' accessible names (the queue's table has one pair per row). */
  label: string;
  onDecided: (decision: PendingDecision) => void;
}

/**
 * FRM-14: Approve or Reject of a thread or reply that waits for a Moderator; Approve shows it to everyone, Reject
 * deletes it (after a confirmation). The server checks the permission and the state again.
 */
export function PendingDecisionButtons({ targetType, targetId, label, onDecided }: PendingDecisionButtonsProps) {
  const decide = useDecidePendingPost(targetType, targetId);
  const send = (decision: PendingDecision) => decide.mutate(decision, { onSuccess: () => onDecided(decision) });
  return (
    <Space orientation="vertical" size="small">
      {decide.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={decide.error instanceof ApiError ? decide.error.message : errorMessage(undefined)}
        />
      )}
      <Space>
        <Button
          size="small"
          type="primary"
          loading={decide.isPending && decide.variables === 'approve'}
          disabled={decide.isPending}
          onClick={() => send('approve')}
          aria-label={`Approve ${label}`}
        >
          Approve
        </Button>
        <Popconfirm
          title="Reject and delete this post?"
          okText="Yes, reject"
          cancelText="Keep it"
          onConfirm={() => send('reject')}
        >
          <Button
            size="small"
            danger
            loading={decide.isPending && decide.variables === 'reject'}
            disabled={decide.isPending}
            aria-label={`Reject ${label}`}
          >
            Reject
          </Button>
        </Popconfirm>
      </Space>
    </Space>
  );
}
