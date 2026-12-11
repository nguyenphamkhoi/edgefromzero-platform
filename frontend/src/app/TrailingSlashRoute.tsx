import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';

/**
 * The old blog's paths keep the trailing slash as canonical (Phase 2 decision 16): the form without it is replaced
 * client-side by the slash form, query and fragment kept; Caddy answers `301` for a full page load.
 */
export function TrailingSlashRoute({ children }: { children: ReactNode }) {
  const { pathname, search, hash } = useLocation();
  if (!pathname.endsWith('/')) return <Navigate replace to={`${pathname}/${search}${hash}`} />;
  return children;
}
