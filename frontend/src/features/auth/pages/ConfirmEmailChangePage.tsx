import { Alert, Spin, Typography } from 'antd';
import { useEffect, useRef } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useConfirmEmailChange } from '../api';
import { tokenFromHash } from '../tokenFromHash';

/** The page of the link sent to the new address: the token comes from the fragment and is posted once. */
export function ConfirmEmailChangePage() {
  usePageTitle('Confirm your new email');
  const { hash } = useLocation();
  const token = tokenFromHash(hash);
  const confirm = useConfirmEmailChange();
  const { mutate } = confirm;
  const sent = useRef(false);
  const heading = useRef<HTMLHeadingElement>(null);

  // The token is single-use: post it once, even when React runs the effect twice.
  useEffect(() => {
    if (!token || sent.current) return;
    sent.current = true;
    mutate({ token });
  }, [token, mutate]);

  const failed = !token || confirm.isError;
  const done = confirm.isSuccess;
  useEffect(() => {
    if (failed || done) heading.current?.focus();
  }, [failed, done]);

  if (done) {
    return (
      <div role="status" style={{ maxWidth: 420, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          Email changed
        </h2>
        <Typography.Paragraph>Your new address is confirmed. Use it the next time you log in.</Typography.Paragraph>
        <Link to="/login">Go to log in</Link>
      </div>
    );
  }

  if (failed) {
    const taken = confirm.error instanceof ApiError && confirm.error.code === 'EMAIL_TAKEN';
    return (
      <div style={{ maxWidth: 420, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          {taken ? 'This address cannot be used' : 'This link is invalid or expired'}
        </h2>
        <Alert
          type="error"
          role="alert"
          showIcon
          title={errorMessage(taken ? 'EMAIL_TAKEN' : 'TOKEN_INVALID')}
          style={{ marginBottom: 16 }}
        />
        <Typography.Paragraph>
          Log in and ask for the change again on the <Link to="/account/security">Security page</Link>.
        </Typography.Paragraph>
      </div>
    );
  }

  return (
    <div role="status" aria-live="polite" style={{ maxWidth: 420, margin: '0 auto' }}>
      <Typography.Title level={2}>Confirming your new email</Typography.Title>
      <Spin />
    </div>
  );
}
