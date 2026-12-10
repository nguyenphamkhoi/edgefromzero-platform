import { OAuthCompletePage } from '../../features/auth/pages/OAuthCompletePage';
import { ConfirmEmailChangePage } from '../../features/auth/pages/ConfirmEmailChangePage';
import { ForgotPasswordPage } from '../../features/auth/pages/ForgotPasswordPage';
import { LoginPage } from '../../features/auth/pages/LoginPage';
import { LoginTotpPage } from '../../features/auth/pages/LoginTotpPage';
import { RegisterPage } from '../../features/auth/pages/RegisterPage';
import { ResendVerificationPage } from '../../features/auth/pages/ResendVerificationPage';
import { AcceptInvitationPage, ResetPasswordPage } from '../../features/auth/pages/SetPasswordPage';
import { VerifyEmailPage } from '../../features/auth/pages/VerifyEmailPage';

// Route group `auth`: login, registration, verification, password reset and invitation pages.
export default function AuthGroup({
  page,
}: {
  page:
    | 'login'
    | 'login-totp'
    | 'register'
    | 'verify-email'
    | 'resend-verification'
    | 'forgot-password'
    | 'reset-password'
    | 'accept-invitation'
    | 'confirm-email-change'
    | 'oauth-complete';
}) {
  switch (page) {
    case 'login':
      return <LoginPage />;
    case 'login-totp':
      return <LoginTotpPage />;
    case 'register':
      return <RegisterPage />;
    case 'verify-email':
      return <VerifyEmailPage />;
    case 'resend-verification':
      return <ResendVerificationPage />;
    case 'forgot-password':
      return <ForgotPasswordPage />;
    case 'reset-password':
      return <ResetPasswordPage />;
    case 'accept-invitation':
      return <AcceptInvitationPage />;
    case 'confirm-email-change':
      return <ConfirmEmailChangePage />;
    case 'oauth-complete':
      return <OAuthCompletePage />;
  }
}
