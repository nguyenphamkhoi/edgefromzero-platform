import { lazy } from 'react';

// One lazy chunk per route group (ARCHITECTURE §8). Later features add their pages inside the group files.
export const PublicGroup = lazy(() => import('./public'));
export const AuthGroup = lazy(() => import('./auth'));
export const AccountGroup = lazy(() => import('./account'));
export const AdminGroup = lazy(() => import('./admin'));
