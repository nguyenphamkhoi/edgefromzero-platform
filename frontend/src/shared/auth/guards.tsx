import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { PageSpinner } from '../components/PageSpinner';
import { hasPerm, useAuthStore } from './authStore';

const STAFF_ROLES = ['ADMIN', 'MODERATOR', 'AUTHOR'];

function useLoginRedirect() {
  const { pathname, search } = useLocation();
  return `/login?next=${encodeURIComponent(pathname + search)}`;
}

/** Lets a signed-in member through; a guest goes to the login page. */
export function RequireAuth() {
  const ready = useAuthStore((s) => s.ready);
  const user = useAuthStore((s) => s.user);
  const login = useLoginRedirect();
  if (!ready) return <PageSpinner />;
  if (!user) return <Navigate to={login} replace />;
  return <Outlet />;
}

/** Lets a member with the permission (or any of the listed ones) through; a guest goes to login, another member to the home page. */
export function RequirePerm({ perm }: { perm: string | string[] }) {
  const ready = useAuthStore((s) => s.ready);
  const user = useAuthStore((s) => s.user);
  const login = useLoginRedirect();
  if (!ready) return <PageSpinner />;
  if (!user) return <Navigate to={login} replace />;
  if (!(Array.isArray(perm) ? perm : [perm]).some((p) => hasPerm(user, p))) return <Navigate to="/" replace />;
  return <Outlet />;
}

/** Where a staff account without the second factor is sent (ADR 0008 point 4; spec IDN-09 §6). */
export const TOTP_SETUP_PATH = '/account/totp-setup';

/**
 * A staff account whose token has `mfa: false` reaches only the TOTP setup (the backend answers `403 MFA_REQUIRED`
 * elsewhere), so every other route sends it there. The layout and its log-out menu stay reachable on the setup page.
 */
export function StaffMfaGate() {
  const ready = useAuthStore((s) => s.ready);
  const user = useAuthStore((s) => s.user);
  const { pathname } = useLocation();
  if (
    ready &&
    user &&
    !user.mfa &&
    user.roles.some((role) => STAFF_ROLES.includes(role)) &&
    pathname !== TOTP_SETUP_PATH
  ) {
    return <Navigate to={TOTP_SETUP_PATH} replace />;
  }
  return <Outlet />;
}
