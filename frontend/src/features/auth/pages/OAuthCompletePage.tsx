import { Alert, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { errorMessage } from '../../../shared/api/errorMessages';
import { refreshAccessToken } from '../../../shared/api/client';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useMfaTicketStore } from '../mfaTicketStore';

/** The ticket of an account with two-factor, handed over in the URL fragment (it never reaches a server). */
function ticketFromHash(hash: string): string {
  return new URLSearchParams(hash.startsWith('#') ? hash.slice(1) : hash).get('mfaTicket') ?? '';
}

/**
 * IDN-08: where the server sends the browser after the provider. `#mfaTicket=…` goes on to the second step;
 * `?error=…` shows the refusal; otherwise the refresh cookie the server just set becomes an access token.
 */
export function OAuthCompletePage() {
  usePageTitle('Signing you in');
  const { hash } = useLocation();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const ticket = ticketFromHash(hash);
  const error = params.get('error');
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (error) return;
    if (ticket) {
      useMfaTicketStore.getState().set(ticket);
      void navigate('/login/totp', { replace: true });
      return;
    }
    let active = true;
    refreshAccessToken().then(
      () => {
        if (active) void navigate('/', { replace: true });
      },
      () => {
        if (active) setFailed(true);
      },
    );
    return () => {
      active = false;
    };
  }, [error, ticket, navigate]);

  if (error || failed) {
    return (
      <div style={{ maxWidth: 420, margin: '0 auto' }}>
        <Typography.Title level={2}>Sign-in failed</Typography.Title>
        <Alert type="error" role="alert" showIcon title={errorMessage('OAUTH_FAILED')} style={{ marginBottom: 16 }} />
        <Link to="/login">Back to log in</Link>
      </div>
    );
  }

  return <PageSpinner />;
}
