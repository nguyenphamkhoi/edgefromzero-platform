import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { PageSpinner } from '../components/PageSpinner';
import { hasPerm, useAuthStore } from './authStore';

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
