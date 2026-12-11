import { Alert, Button, Typography } from 'antd';
import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { tokenFromHash } from '../../auth/tokenFromHash';
import { useUnsubscribeByToken } from '../api';

/**
 * `/unsubscribe#token=…`: the body link of every notification, digest and newsletter email (ADR 0030). The token is read
 * from the fragment once and taken out of the address bar; nothing is sent until the button is pressed. The server
 * answers the same for every token, so the page says the same for every token too.
 */
export function UnsubscribePage() {
  usePageTitle('Unsubscribe');
  const { hash, pathname, search } = useLocation();
  const navigate = useNavigate();
  const [token] = useState(() => tokenFromHash(hash));
  const unsubscribe = useUnsubscribeByToken();
  const heading = useRef<HTMLHeadingElement>(null);

  // Keep the secret out of the address bar, the history and a shared screenshot.
  useEffect(() => {
    if (hash) navigate({ pathname, search }, { replace: true });
  }, [hash, pathname, search, navigate]);

  const done = unsubscribe.isSuccess;
  useEffect(() => {
    if (done) heading.current?.focus();
  }, [done]);

  if (done) {
    return (
      <div role="status" style={{ maxWidth: 480, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          Unsubscribed
        </h2>
        <Typography.Paragraph>If the link was valid, these emails are now off.</Typography.Paragraph>
        <Typography.Paragraph>
          Choose what you hear about on your <Link to="/account/preferences">notification preferences</Link>.
        </Typography.Paragraph>
      </div>
    );
  }

  if (!token) {
    return (
      <div style={{ maxWidth: 480, margin: '0 auto' }}>
        <Typography.Title level={2}>Unsubscribe</Typography.Title>
        <Typography.Paragraph>
          This link is incomplete. Use the link in the email again, or choose what you hear about on your{' '}
          <Link to="/account/preferences">notification preferences</Link>.
        </Typography.Paragraph>
      </div>
    );
  }

  return (
    <div style={{ maxWidth: 480, margin: '0 auto' }}>
      <Typography.Title level={2}>Unsubscribe</Typography.Title>
      <Typography.Paragraph>Stop the emails this link came with. No login is needed.</Typography.Paragraph>
      {unsubscribe.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={errorMessage(unsubscribe.error instanceof ApiError ? unsubscribe.error.code : undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Button type="primary" loading={unsubscribe.isPending} onClick={() => unsubscribe.mutate(token)}>
        Unsubscribe from these emails
      </Button>
    </div>
  );
}
