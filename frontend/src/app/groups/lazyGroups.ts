import { lazy } from 'react';

// One lazy chunk per route group (ARCHITECTURE §8). Later features add their pages inside the group files.
export const PublicGroup = lazy(() => import('./public'));
export const AuthGroup = lazy(() => import('./auth'));
export const AccountGroup = lazy(() => import('./account'));
export const AdminGroup = lazy(() => import('./admin'));
/** The forum composer and edit dialog (FRM-03), also loaded on demand from the public thread page. */
export const ForumWriteGroup = lazy(() => import('./forumWrite'));
/** The private trading journal (JRN-01): never imported by the public chunk. */
export const JournalGroup = lazy(() => import('./journal'));
