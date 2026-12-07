import { Alert, Button, Typography } from 'antd';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { useAuthStore } from '../../../shared/auth/authStore';
import { useTotpDisable, useTotpStatus } from '../api';
import { disableSchema } from '../schemas';
import { CodeForm } from './CodeForm';

const STAFF_ROLES = ['ADMIN', 'MODERATOR', 'AUTHOR'];

/** The "Two-factor authentication" section of the security page: status, and turning it off with a code. */
export function TotpSection() {
  const status = useTotpStatus();
  const disable = useTotpDisable();
  const staff = useAuthStore((s) => s.user?.roles.some((role) => STAFF_ROLES.includes(role)) ?? false);
  const [asking, setAsking] = useState(false);

  if (status.isPending) return <PageSpinner />;
  const data = status.data;

  return (
    <section aria-labelledby="totp-heading">
      <Typography.Title level={3} id="totp-heading">
        Two-factor authentication
      </Typography.Title>
      {data?.enabled ? (
        <>
          <Typography.Paragraph>
            On since{' '}
            {data.confirmedAt ? new Date(data.confirmedAt).toLocaleDateString('en-GB', { dateStyle: 'long' }) : 'now'}.
            Recovery codes left: {data.recoveryCodesLeft}.
          </Typography.Paragraph>
          {staff ? (
            <Alert type="info" showIcon title="Two-factor authentication is required for staff accounts." />
          ) : asking ? (
            <CodeForm
              id="totp-disable-code"
              label="Code or recovery code"
              submitLabel="Turn off"
              danger
              schema={disableSchema}
              pending={disable.isPending}
              error={disable.error}
              onSubmit={(code) => disable.mutate({ code }, { onSuccess: () => setAsking(false) })}
            />
          ) : (
            <Button danger onClick={() => setAsking(true)}>
              Turn off
            </Button>
          )}
        </>
      ) : (
        <>
          <Typography.Paragraph>
            Add a second step to your login with an authenticator app. Staff accounts must have it.
          </Typography.Paragraph>
          <Link to="/account/totp-setup">Set up two-factor authentication</Link>
        </>
      )}
    </section>
  );
}
