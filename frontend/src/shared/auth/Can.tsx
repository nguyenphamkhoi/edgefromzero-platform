import type { ReactNode } from 'react';
import { hasPerm, useAuthStore } from './authStore';

interface CanProps {
  perm: string;
  children: ReactNode;
  fallback?: ReactNode;
}

/** Hides UI the member has no permission for; the backend is the real check. */
export function Can({ perm, children, fallback = null }: CanProps) {
  const allowed = useAuthStore((s) => hasPerm(s.user, perm));
  return <>{allowed ? children : fallback}</>;
}
