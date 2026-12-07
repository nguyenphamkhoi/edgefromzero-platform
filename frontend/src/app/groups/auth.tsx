import { LoginPage } from '../../features/auth/pages/LoginPage';
import { RegisterPage } from '../../features/auth/pages/RegisterPage';
import { ResendVerificationPage } from '../../features/auth/pages/ResendVerificationPage';
import { VerifyEmailPage } from '../../features/auth/pages/VerifyEmailPage';

// Route group `auth`: login, registration, verification pages; password reset joins here.
export default function AuthGroup({ page }: { page: 'login' | 'register' | 'verify-email' | 'resend-verification' }) {
  switch (page) {
    case 'login':
      return <LoginPage />;
    case 'register':
      return <RegisterPage />;
    case 'verify-email':
      return <VerifyEmailPage />;
    case 'resend-verification':
      return <ResendVerificationPage />;
  }
}
