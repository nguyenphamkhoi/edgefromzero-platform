import { LoginPage } from '../../features/auth/pages/LoginPage';
import { RegisterPage } from '../../features/auth/pages/RegisterPage';

// Route group `auth`: login, registration, password reset and verification pages join here.
export default function AuthGroup({ page }: { page: 'login' | 'register' }) {
  return page === 'login' ? <LoginPage /> : <RegisterPage />;
}
