import { Alert, Spin, Typography } from 'antd';
import { useEffect, useRef } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useVerifyEmail } from '../api';
import { ResendVerificationForm } from './ResendVerificationPage';

/** The emailed link is `/verify-email#token=<token>`: the fragment never reaches a server log. */
function tokenFrom(hash: string): string {
  return new URLSearchParams(hash.startsWith('#') ? hash.slice(1) : hash).get('token') ?? '';
}

export function VerifyEmailPage() {
  usePageTitle('Verify your email');
  const { hash } = useLocation();
  const token = tokenFrom(hash);
  const verify = useVerifyEmail();
  const { mutate } = verify;
  const sent = useRef(false);
  const heading = useRef<HTMLHeadingElement>(null);

  // The token is single-use: post it once, even when React runs the effect twice.
  useEffect(() => {
    if (!token || sent.current) return;
    sent.current = true;
    mutate({ token });
  }, [token, mutate]);

  const failed = !token || verify.isError;
  const done = verify.isSuccess;
  useEffect(() => {
    if (failed || done) heading.current?.focus();
  }, [failed, done]);

  if (done) {
    return (
      <div role="status" style={{ maxWidth: 420, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          Email verified
        </h2>
        <Typography.Paragraph>Your address is confirmed and your account is active.</Typography.Paragraph>
        <Link to="/login">Go to log in</Link>
      </div>
    );
  }

  if (failed) {
    const detail =
      verify.error instanceof ApiError && verify.error.code !== 'TOKEN_INVALID'
        ? verify.error.message
        : errorMessage('TOKEN_INVALID');
    return (
      <div style={{ maxWidth: 420, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          This link is invalid or expired
        </h2>
        <Alert type="error" role="alert" showIcon title={detail} style={{ marginBottom: 16 }} />
        <Typography.Paragraph>Enter your email address and we will send you a new link.</Typography.Paragraph>
        <ResendVerificationForm />
      </div>
    );
  }

  return (
    <div role="status" aria-live="polite" style={{ maxWidth: 420, margin: '0 auto' }}>
      <Typography.Title level={2}>Verifying your email</Typography.Title>
      <Spin />
    </div>
  );
}
