import { Alert, Spin, Typography } from 'antd';
import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { tokenFromHash } from '../../auth/tokenFromHash';
import { useConfirmNewsletterSubscription } from '../api';

/**
 * `/subscribe/confirm#token=…`: the link of the double opt-in email (ADR 0026). The token is read from the fragment
 * once, taken out of the address bar and posted once; the page shows the success or "This link has expired" with a way
 * back to the form.
 */
export function SubscribeConfirmPage() {
  usePageTitle('Confirm your subscription');
  const { hash, pathname, search } = useLocation();
  const navigate = useNavigate();
  const [token] = useState(() => tokenFromHash(hash));
  const confirm = useConfirmNewsletterSubscription();
  const { mutate } = confirm;
  const sent = useRef(false);
  const heading = useRef<HTMLHeadingElement>(null);

  // Keep the secret out of the address bar, the history and a shared screenshot.
  useEffect(() => {
    if (hash) navigate({ pathname, search }, { replace: true });
  }, [hash, pathname, search, navigate]);

  // The token is single-use: post it once, even when React runs the effect twice.
  useEffect(() => {
    if (!token || sent.current) return;
    sent.current = true;
    mutate(token);
  }, [token, mutate]);

  const failed = !token || confirm.isError;
  const done = confirm.isSuccess;
  useEffect(() => {
    if (failed || done) heading.current?.focus();
  }, [failed, done]);

  if (done) {
    return (
      <div role="status" style={{ maxWidth: 480, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          You are subscribed
        </h2>
        <Typography.Paragraph>Your address is confirmed. The next newsletter will reach you.</Typography.Paragraph>
        <Link to="/">Go to the blog</Link>
      </div>
    );
  }

  if (failed) {
    const error = confirm.error instanceof ApiError ? confirm.error : undefined;
    const known = !error || error.code === 'NEWSLETTER_TOKEN_INVALID' || error.code === 'VALIDATION_FAILED';
    return (
      <div style={{ maxWidth: 480, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          This link has expired
        </h2>
        <Alert
          type="error"
          role="alert"
          showIcon
          title={known ? errorMessage('NEWSLETTER_TOKEN_INVALID') : errorMessage(error?.code)}
          style={{ marginBottom: 16 }}
        />
        <Typography.Paragraph>
          <Link to="/subscribe/">Subscribe again</Link> to get a new link.
        </Typography.Paragraph>
      </div>
    );
  }

  return (
    <div role="status" aria-live="polite" style={{ maxWidth: 480, margin: '0 auto' }}>
      <Typography.Title level={2}>Confirming your subscription</Typography.Title>
      <Spin />
    </div>
  );
}
