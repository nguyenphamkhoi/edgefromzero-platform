import { Alert, Button, Modal, Skeleton, Typography } from 'antd';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { GENERIC_ERROR_MESSAGE } from '../../../shared/api/errorMessages';
import { useMyProfile } from '../../profile/api';
import { useOAuthLinks, useUnlinkOAuth } from '../api';

const PROVIDER_NAMES: Record<string, string> = { google: 'Google', github: 'GitHub', fake: 'Fake (local test)' };

function providerName(provider: string): string {
  return PROVIDER_NAMES[provider] ?? provider;
}

function formatInZone(iso: string, timeZone: string): string {
  const options: Intl.DateTimeFormatOptions = { dateStyle: 'medium' };
  try {
    return new Intl.DateTimeFormat('en-GB', { ...options, timeZone }).format(new Date(iso));
  } catch {
    return new Intl.DateTimeFormat('en-GB', { ...options, timeZone: 'UTC' }).format(new Date(iso));
  }
}

/** IDN-08: the outside logins (Google, GitHub) linked to the account, each with "Unlink". */
export function LinkedLogins() {
  const links = useOAuthLinks();
  const profile = useMyProfile();
  const unlink = useUnlinkOAuth();
  const [target, setTarget] = useState<string | null>(null);
  const timeZone = profile.data?.timeZone ?? 'UTC';

  function confirm() {
    if (!target) return;
    unlink.mutate(target, { onSuccess: () => setTarget(null) });
  }

  function close() {
    setTarget(null);
    unlink.reset();
  }

  const error = unlink.error instanceof ApiError ? unlink.error : undefined;

  return (
    <section aria-labelledby="linked-logins-heading">
      <Typography.Title level={4} id="linked-logins-heading">
        Linked logins
      </Typography.Title>
      {links.isPending && <Skeleton active paragraph={{ rows: 1 }} />}
      {links.isError && (
        <Alert
          type="error"
          showIcon
          title={links.error instanceof ApiError ? links.error.message : GENERIC_ERROR_MESSAGE}
        />
      )}
      {links.data && links.data.length === 0 && (
        <Typography.Paragraph type="secondary">
          No Google or GitHub login is linked. Log in with one of them once with the same verified email address to link
          it.
        </Typography.Paragraph>
      )}
      {links.data && links.data.length > 0 && (
        <ul aria-label="Linked logins" style={{ listStyle: 'none', padding: 0, margin: 0 }}>
          {links.data.map((link) => (
            <li
              key={link.provider}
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
                <Typography.Text strong>{providerName(link.provider)}</Typography.Text>
                <br />
                <Typography.Text type="secondary">Linked {formatInZone(link.linkedAt, timeZone)}</Typography.Text>
              </div>
              <Button onClick={() => setTarget(link.provider)} aria-label={`Unlink ${providerName(link.provider)}`}>
                Unlink
              </Button>
            </li>
          ))}
        </ul>
      )}
      <Modal
        title={`Unlink ${target ? providerName(target) : 'login'}?`}
        open={target !== null}
        okText="Unlink"
        okButtonProps={{ danger: true, loading: unlink.isPending }}
        cancelText="Cancel"
        onOk={confirm}
        onCancel={close}
      >
        <Typography.Paragraph>
          You will no longer be able to log in with {target ? providerName(target) : 'it'}.
        </Typography.Paragraph>
        {unlink.isError && (
          <Alert
            type="error"
            showIcon
            title={error ? error.message : GENERIC_ERROR_MESSAGE}
            description={
              error?.code === 'PASSWORD_REQUIRED' ? <Link to="/forgot-password">Set a password</Link> : undefined
            }
          />
        )}
      </Modal>
    </section>
  );
}
