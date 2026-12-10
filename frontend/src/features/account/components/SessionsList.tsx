import { Alert, Button, Modal, Skeleton, Tag, Typography } from 'antd';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { GENERIC_ERROR_MESSAGE } from '../../../shared/api/errorMessages';
import { useMyProfile } from '../../profile/api';
import { useMySessions, useRevokeSession } from '../api';
import type { MySession } from '../types';

function formatInZone(iso: string, timeZone: string): string {
  const options: Intl.DateTimeFormatOptions = { dateStyle: 'medium', timeStyle: 'short' };
  try {
    return new Intl.DateTimeFormat('en-GB', { ...options, timeZone }).format(new Date(iso));
  } catch {
    return new Intl.DateTimeFormat('en-GB', { ...options, timeZone: 'UTC' }).format(new Date(iso));
  }
}

function errorText(error: unknown): string {
  return error instanceof ApiError ? error.message : GENERIC_ERROR_MESSAGE;
}

/** IDN-14: the devices where the account is signed in, with "End session" per row. */
export function SessionsList() {
  const navigate = useNavigate();
  const sessions = useMySessions();
  const profile = useMyProfile();
  const revoke = useRevokeSession();
  const [target, setTarget] = useState<MySession | null>(null);
  const timeZone = profile.data?.timeZone ?? 'UTC';

  function confirm() {
    if (!target) return;
    const ended = target;
    revoke.mutate(ended, {
      onSuccess: () => {
        setTarget(null);
        if (ended.current) {
          void navigate('/');
        }
      },
    });
  }

  function close() {
    setTarget(null);
    revoke.reset();
  }

  return (
    <section aria-labelledby="signed-in-heading">
      <Typography.Title level={4} id="signed-in-heading">
        Where you&apos;re signed in
      </Typography.Title>
      {sessions.isPending && <Skeleton active paragraph={{ rows: 2 }} />}
      {sessions.isError && <Alert type="error" showIcon message={errorText(sessions.error)} />}
      {sessions.data && (
        <ul aria-label="Sessions" style={{ listStyle: 'none', padding: 0, margin: 0 }}>
          {sessions.data.map((session) => (
            <li
              key={session.id}
              style={{
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
                gap: 16,
                padding: '12px 0',
                borderBottom: '1px solid rgba(5, 5, 5, 0.06)',
              }}
            >
              <div>
                <Typography.Text strong>{session.device}</Typography.Text>
                {session.current && (
                  <Tag color="green" style={{ marginInlineStart: 8 }}>
                    This device
                  </Tag>
                )}
                <br />
                <Typography.Text type="secondary">
                  {session.ip ? `IP ${session.ip} · ` : ''}Last used {formatInZone(session.lastUsedAt, timeZone)}
                </Typography.Text>
              </div>
              <Button onClick={() => setTarget(session)} aria-label={`End session on ${session.device}`}>
                End session
              </Button>
            </li>
          ))}
        </ul>
      )}
      <Modal
        title="End this session?"
        open={target !== null}
        okText="End session"
        okButtonProps={{ danger: true, loading: revoke.isPending }}
        cancelText="Cancel"
        onOk={confirm}
        onCancel={close}
      >
        <Typography.Paragraph>
          {target?.current
            ? 'This is the browser you are using now. You will be logged out here.'
            : `${target?.device ?? 'That device'} will be logged out. It may keep working for up to 15 minutes until its short-lived access ends.`}
        </Typography.Paragraph>
        {revoke.error && <Alert type="error" showIcon message={errorText(revoke.error)} />}
      </Modal>
    </section>
  );
}
