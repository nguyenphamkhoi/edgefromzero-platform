import { Alert, Button, Checkbox, Popconfirm, Space, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { hasPerm, useAuthStore } from '../../../../shared/auth/authStore';
import { SanctionDialog } from '../../users/components/SanctionDialog';
import { useDecideReports } from '../api';
import type { DecisionResult, ModerationQueueDetail, ReportDecisionValue } from '../types';

interface ReportDecisionPanelProps {
  item: ModerationQueueDetail;
  onDecided: (result: DecisionResult) => void;
}

/**
 * FRM-12: the decision on every open Report of a target. A Member target takes only Dismiss and Mute author; Mute
 * author first opens identity's mute dialog unless the author is muted already; "Request a ban" goes with every
 * decision but Dismiss and needs an author. The server checks every rule again.
 */
export function ReportDecisionPanel({ item, onDecided }: ReportDecisionPanelProps) {
  const user = useAuthStore((s) => s.user);
  const decide = useDecideReports(item.targetType, item.targetId);
  const [banRequest, setBanRequest] = useState(false);
  const [muting, setMuting] = useState(false);
  const { target } = item;
  const content = item.targetType !== 'MEMBER';
  const authorId = target.authorId ?? null;
  const muted = !!target.authorMutedUntil;
  const noun = item.targetType === 'THREAD' ? 'thread' : 'reply';

  const send = (decision: ReportDecisionValue) =>
    decide.mutate(
      { decision, banRequest: banRequest && decision !== 'DISMISS' ? true : undefined },
      { onSuccess: onDecided },
    );

  return (
    <section aria-label="Decision">
      <Typography.Title level={5}>Decision</Typography.Title>
      {decide.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={decide.error instanceof ApiError ? decide.error.message : errorMessage(undefined)}
          style={{ marginBottom: 12 }}
        />
      )}
      <Checkbox
        checked={banRequest}
        disabled={!authorId}
        onChange={(e) => setBanRequest(e.target.checked)}
        style={{ marginBottom: 12 }}
      >
        Request a ban
      </Checkbox>
      {banRequest && (
        <Typography.Paragraph type="secondary">
          Administrators are asked to ban the author; a ban request goes with Hide, Delete or Mute author.
        </Typography.Paragraph>
      )}
      <Space wrap>
        <Button disabled={banRequest || decide.isPending} onClick={() => send('DISMISS')}>
          Dismiss
        </Button>
        {content && (
          <Button disabled={decide.isPending} onClick={() => send('HIDE')}>
            Hide
          </Button>
        )}
        {content && (
          <Popconfirm
            title={`Delete this ${noun}?`}
            description="Members lose it for good; the reports are closed as upheld."
            okText="Yes, delete"
            cancelText="Keep it"
            onConfirm={() => send('DELETE')}
          >
            <Button danger disabled={decide.isPending}>
              Delete
            </Button>
          </Popconfirm>
        )}
        {authorId && muted && (
          <Button disabled={decide.isPending} onClick={() => send('MUTE_AUTHOR')}>
            Mute author
          </Button>
        )}
        {authorId && !muted && hasPerm(user, 'USER_MUTE') && (
          <Button disabled={decide.isPending} onClick={() => setMuting(true)}>
            Mute author…
          </Button>
        )}
      </Space>
      {authorId && muted && (
        <Typography.Paragraph type="secondary" style={{ marginTop: 8 }}>
          The author is muted until {new Date(target.authorMutedUntil as string).toLocaleString()}.
        </Typography.Paragraph>
      )}
      {authorId && (
        <SanctionDialog
          userId={authorId}
          kind="mute"
          open={muting}
          onClose={() => setMuting(false)}
          onSanctioned={() => send('MUTE_AUTHOR')}
        />
      )}
    </section>
  );
}
