import { Suspense, type ReactNode } from 'react';
import { createBrowserRouter, type RouteObject } from 'react-router-dom';
import { RequireAuth, RequirePerm, StaffMfaGate } from '../shared/auth/guards';
import { PageSpinner } from '../shared/components/PageSpinner';
import { AccountGroup, AdminGroup, AuthGroup, ForumWriteGroup, JournalGroup, PublicGroup } from './groups/lazyGroups';
import { SITE_PAGES } from '../features/blog/types';
import { PublicLayout } from './layouts/PublicLayout';
import { RouteErrorPage } from './RouteErrorPage';
import { TrailingSlashRoute } from './TrailingSlashRoute';

function lazyGroup(node: ReactNode) {
  return <Suspense fallback={<PageSpinner />}>{node}</Suspense>;
}

/**
 * Staff permissions that open the admin area (an Author enters with `POST_WRITE`); each page and menu item checks its own
 * permission again.
 */
export const ADMIN_ENTRY_PERMS = [
  'USER_MANAGE',
  'POST_WRITE',
  'POST_PUBLISH',
  'CATEGORY_MANAGE',
  'MODERATION_QUEUE',
  'FORUM_MODERATE',
  'SITE_SETTINGS',
  'AUDIT_READ',
  'DASHBOARD_VIEW',
  'TEMPLATE_EDIT',
  'NEWSLETTER_SEND',
];

export const routes: RouteObject[] = [
  {
    element: <StaffMfaGate />,
    // MIG-05 (decision 21): the 500 page; the boundary inside the layout keeps the header and footer around it.
    errorElement: <RouteErrorPage />,
    children: [
      {
        element: <PublicLayout />,
        children: [
          {
            errorElement: <RouteErrorPage />,
            children: [
              { index: true, element: lazyGroup(<PublicGroup page="home" />) },
              // CMS-12: the old blog's post addresses, the trailing slash canonical (Phase 2 decision 16).
              {
                path: 'posts',
                element: <TrailingSlashRoute>{lazyGroup(<PublicGroup page="posts" />)}</TrailingSlashRoute>,
              },
              {
                path: 'posts/:slug',
                element: <TrailingSlashRoute>{lazyGroup(<PublicGroup page="post" />)}</TrailingSlashRoute>,
              },
              // CMS-05: the Topic pages and the Gotchas list, the trailing slash canonical as for Posts.
              {
                path: 'topics/:slug',
                element: <TrailingSlashRoute>{lazyGroup(<PublicGroup page="topic" />)}</TrailingSlashRoute>,
              },
              {
                path: 'gotchas',
                element: <TrailingSlashRoute>{lazyGroup(<PublicGroup page="gotchas" />)}</TrailingSlashRoute>,
              },
              // CMS-09: the search page keeps the old blog's trailing slash (`/search/?q=`).
              {
                path: 'search',
                element: <TrailingSlashRoute>{lazyGroup(<PublicGroup page="search" />)}</TrailingSlashRoute>,
              },
              // CMS-04: a Series page keeps the old blog's trailing slash like the post addresses.
              {
                path: 'series/:slug',
                element: <TrailingSlashRoute>{lazyGroup(<PublicGroup page="series" />)}</TrailingSlashRoute>,
              },
              { path: 'members/:handle', element: lazyGroup(<PublicGroup page="member" />) },
              { path: 'forum', element: lazyGroup(<PublicGroup page="forum" />) },
              // CMS-18: the Site pages at fixed addresses; an unknown path under them falls through to the not-found page.
              ...SITE_PAGES.map(({ slug }) => ({
                path: slug,
                element: (
                  <TrailingSlashRoute>{lazyGroup(<PublicGroup page="sitePage" slug={slug} />)}</TrailingSlashRoute>
                ),
              })),
              // Forum addresses have no trailing slash and the thread number is the key (Phase 2 decision 16).
              { path: 'forum/c/:slug', element: lazyGroup(<PublicGroup page="forumCategory" />) },
              { path: 'forum/tag/:slug', element: lazyGroup(<PublicGroup page="forumTag" />) },
              { path: 'forum/t/:number/:slug?', element: lazyGroup(<PublicGroup page="forumThread" />) },
              // The body link of every non-account email: the token in the fragment, no login (NTF-04, ADR 0030).
              { path: 'unsubscribe', element: lazyGroup(<PublicGroup page="unsubscribe" />) },
              // NTF-06: the newsletter form keeps the old blog's trailing slash; the double opt-in link has the token in
              // the fragment (ADR 0026).
              {
                path: 'subscribe',
                element: <TrailingSlashRoute>{lazyGroup(<PublicGroup page="subscribe" />)}</TrailingSlashRoute>,
              },
              { path: 'subscribe/confirm', element: lazyGroup(<PublicGroup page="subscribeConfirm" />) },
              { path: 'preview', element: lazyGroup(<PublicGroup page="preview" />) },
              { path: 'login', element: lazyGroup(<AuthGroup page="login" />) },
              { path: 'login/totp', element: lazyGroup(<AuthGroup page="login-totp" />) },
              { path: 'register', element: lazyGroup(<AuthGroup page="register" />) },
              { path: 'verify-email', element: lazyGroup(<AuthGroup page="verify-email" />) },
              { path: 'verify-email/resend', element: lazyGroup(<AuthGroup page="resend-verification" />) },
              { path: 'forgot-password', element: lazyGroup(<AuthGroup page="forgot-password" />) },
              { path: 'reset-password', element: lazyGroup(<AuthGroup page="reset-password" />) },
              { path: 'accept-invitation', element: lazyGroup(<AuthGroup page="accept-invitation" />) },
              { path: 'auth/complete', element: lazyGroup(<AuthGroup page="oauth-complete" />) },
              { path: 'confirm-email-change', element: lazyGroup(<AuthGroup page="confirm-email-change" />) },
              // The emailed export link: the token authorises it, so it sits outside RequireAuth (IDN-12).
              { path: 'account/export', element: lazyGroup(<AccountGroup page="export" />) },
              // The guards live in the entry chunk; the groups they protect stay lazy.
              {
                element: <RequireAuth />,
                children: [
                  { path: 'account/*', element: lazyGroup(<AccountGroup />) },
                  { path: 'forum/new', element: lazyGroup(<ForumWriteGroup page="new" />) },
                  { path: 'journal/*', element: lazyGroup(<JournalGroup />) },
                ],
              },
              {
                element: <RequirePerm perm={ADMIN_ENTRY_PERMS} />,
                children: [{ path: 'admin/*', element: lazyGroup(<AdminGroup />) }],
              },
              { path: '*', element: lazyGroup(<PublicGroup page="notFound" />) },
            ],
          },
        ],
      },
    ],
  },
];

export const router = createBrowserRouter(routes);
