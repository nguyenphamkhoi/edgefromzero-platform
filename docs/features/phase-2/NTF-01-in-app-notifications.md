# NTF-01 — In-app notifications

| | |
|---|---|
| Phase | 2 — Community |
| Module | notification (+ identity facade, frontend) |
| Status | Done |
| Depends on | P0 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, NTF-01 |

Slices: A notification · B identity (`MemberContacts.emailsOf`, plan decision 42) · C frontend

## 1. Goal

A Member sees a bell with the number of unread notifications, reads the list and marks one or all as read; other modules'
events turn into rows through one application API that NTF-04 later extends with the channel decision.

## 2. API

All under `/api/v1/me/notifications`, authenticated (any logged-in account, a staff token with `mfa: false` included).

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/me/notifications?page&size&unreadOnly` (`listMyNotifications`) | own rows | — | `200` page of `{id, type, title, link, read, createdAt}`, newest first, size ≤ 100 | `400 VALIDATION_FAILED`, `401` |
| GET | `/api/v1/me/notifications/unread-count` (`countMyUnreadNotifications`) | own rows | — | `200 {count}` | `401` |
| POST | `/api/v1/me/notifications/{id}/read` (`markNotificationRead`) | own row | — | `204`, also when already read | `401`, `404 NOT_FOUND` (absent or another Member's) |
| POST | `/api/v1/me/notifications/read-all` (`markAllNotificationsRead`) | own rows | — | `200 {marked}` | `401` |

## 3. Rules and acceptance criteria

- [x] Bell with unread count (polled every 60 s), list, mark one or all read; types: reply to watched thread, mention, accepted answer, report outcome, moderation queue (staff), rule alert (Phase 3), weekly review due (Phase 3); own rows only (`404` otherwise)
- [x] Types are the enum `NotificationType`: `REPLY_IN_WATCHED`, `MENTION`, `ANSWER_ACCEPTED`, `REPORT_OUTCOME`, `MODERATION_QUEUE`, `RULE_ALERT`, `WEEKLY_REVIEW_DUE`; the last two are reserved (nothing writes them in Phase 2); `NEW_POST` is a preference only and never a row (plan decision 10) (derived)
- [x] Application API `Notifications.notify(Set<UUID> recipients, NotificationType type, String title, String link, UUID sourceEventId)`: one row per recipient, in the caller's transaction (`Propagation.MANDATORY`), `INSERT … ON CONFLICT (user_id, source_event_id, type) DO NOTHING`, returns the rows written; delivering the same event twice writes nothing more (derived)
- [x] `title` is plain text (at most 200 characters, longer is cut with an ellipsis); `link` is a site-relative path starting with `/` (never an absolute URL, never `//`), refused with `IllegalArgumentException` otherwise, so the bell cannot become an open redirect (derived)
- [x] Marking read is one conditional `UPDATE … WHERE id = ? AND user_id = sub`; `read-all` touches only the caller's unread rows; both idempotent (derived)
- [x] The unread count and the list read only `user_id = sub`; the list uses the index (`user_id`, `read_at`, `created_at DESC`), no N+1 (derived)
- [x] Job `notification.notification-cleanup` (daily 03:50 UTC, cron from `platform.notification.notification-cleanup-cron`, disabled in tests) deletes rows older than 180 days in batches of 1000; idempotent (derived)
- [x] `notification.account-deletion` (Phase 1 subscriber on `identity.user.deleted`) also deletes the account's notifications; `NotificationDataExporter` adds the member's notifications to `notification.json` (plan decision 33) (derived)
- [x] Hand-over to NTF-04: `notify` keeps this signature; NTF-04 adds the channel decision inside it. Until then every type is written as a row (derived)
- [x] (slice B, hand-over to NTF-04 and NTF-06, both wave 2) `identity.facade.MemberContacts.emailsOf(Set<UUID>)` returns `Map<UUID, String>` for accounts that are `ACTIVE`, with a verified email and without an active Ban only; at most 500 ids per call (more is an `IllegalArgumentException`); for notification emails only (ADR 0031); unit and integration tests for each exclusion (derived, plan decision 42)

## 4. Data and events

Migration `V202612110300__notification_notifications.sql` (DATABASE §8): `notification.notifications` (S): `user_id UUID NOT NULL`
(no foreign key, another module's id), `type VARCHAR(32)` with `notifications_type_chk`, `title VARCHAR(200)`, `link VARCHAR(300)`,
`read_at TIMESTAMPTZ NULL`, `source_event_id UUID NOT NULL`; `notifications_source_uq` (`user_id`, `source_event_id`, `type`); index
`notifications_user_idx` (`user_id`, `read_at`, `created_at DESC`). Events: none published or subscribed here; subscribers
that call `notify` come with FRM-05, FRM-07, FRM-10, FRM-12 (ARCHITECTURE §6.4). Job row in ARCHITECTURE §11 already exists.

## 5. Security

Data-level check on every method: `user_id = sub`, another Member's id answers `404` (tests: read and mark a row of another Member).
Titles carry no email address, IP or text a Member typed beyond a thread title or a handle; the list is `Cache-Control: private,
no-store`. Polling is covered by the request rate limiter (OPS-05); no extra limit. No audit entry (not a sensitive action).

## 6. Frontend

`features/notifications` (`api.ts` hooks with key factory, `components/NotificationBell.tsx`, `pages/NotificationsPage.tsx`).
`NotificationBell` sits in `PublicLayout`, `AccountLayout` and `AdminLayout` for a logged-in Member: unread badge ("99+" above 99),
a menu with the latest 10, "Mark all as read", link "See all"; `refetchInterval: 60000`, no polling for a Guest or a hidden tab; opening a
row marks it read and follows its `link`. `/account/notifications` (account group): the paginated list with unread filter.
The bell is small and lives in the entry chunk; it imports nothing from admin, journal or TipTap. Keyboard: the menu is a
disclosure button with focus return; tests for badge, mark one, mark all, 404 handling.

## 7. Result

Slices A (notification), B (identity) and C (frontend) done.

- A notification: migration `V202612110300__notification_notifications.sql` (DATABASE §8; checks `notifications_type_chk`,
  `notifications_title_chk`, `notifications_link_chk` as the safety net of the code's rules). Package
  `notification.inapp`: domain `NotificationType` (decision 10's seven types), `NotificationTitle` (one line, cut to 200
  code points with `…`), `NotificationLink` (site-relative path); application `Notifications.notify` (`MANDATORY`, one
  `INSERT … SELECT unnest(ids, userIds) ON CONFLICT (user_id, source_event_id, type) DO NOTHING`, recipients sorted,
  returns the rows written), `MyNotifications` (list, unread count, mark one, mark all; every statement filters
  `user_id = sub`), `NotificationCleanup` (180 days, batches of 1000), `NotificationErasure`, `NotificationExport`,
  `NotificationStore`; infrastructure `JdbcNotificationStore`, `NotificationCleanupJob`
  (`platform.notification.notification-cleanup-cron`, `0 50 3 * * *`, `-` in tests); api `MyNotificationsController`.
  `notification.account-deletion` now erases the account's notifications too (decision 33); `NotificationDataExporter`
  adds `notifications` (type, title, link, createdAt, readAt) to `notification.json`.
- B identity: `identity.facade.MemberContacts.emailsOf(Set<UUID>)` → `Map<UUID, String>`, implemented by
  `directory.infrastructure.JdbcMemberContacts` in one statement (`ACTIVE`, `email_verified_at` set, no active `BAN`);
  more than 500 ids is an `IllegalArgumentException`.
- API (operation ids): `listMyNotifications` (`page` default 0, `size` default 20, 1–100, `unreadOnly` default false →
  `NotificationPage {items, page, size, total}`), `countMyUnreadNotifications` (`UnreadCount {count}`),
  `markNotificationRead` (204; 404 `NOT_FOUND`), `markAllNotificationsRead` (`MarkedCount {marked}`). No new error code.
- Tests: `NotificationValuesTest`, `NotificationsTest` (fake store), `AccountDeletionSubscribersTest`; `NotificationsIT`
  (notify in and without a transaction, rollback, same event twice and from four threads at once, the link check, each
  endpoint's cases, a staff token without MFA, another Member's row → 404, clean-up), `AccountDeletionSubscribersIT`,
  `NotificationDataExporterIT`; `JdbcMemberContactsTest`, `MemberContactsIT` (one test per exclusion: unverified,
  pending, deletion scheduled, deleted, active permanent or timed ban; lifted or expired ban included).
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=notification` (120 unit,
  52 IT), `./mvnw -B clean verify -Dmodule=identity` (627 unit, 202 IT), `spotless:check`, `sh scripts/gen-api.sh`
  (frontend `typecheck` green on the new `api.ts`). JaCoCo's 80 % check on domain + application passed in both runs.
- Deviations: (1) The link rule is stricter than §3: printable ASCII only, no white space or backslash (`/\host` is
  `//host` to a browser). (2) White space and control characters in a title become one space. (3) `notify` with no
  recipients writes nothing and returns 0; a null recipient id is an `IllegalArgumentException`. (4) All four endpoints
  answer `Cache-Control: private, no-store`, not only the list. (5) The cron property has no environment variable (like
  the identity jobs), so no `.env.example` row. (6) No `@PreAuthorize` on `MyNotifications`: there is no permission for
  one's own rows; the security chain requires a token on `/api/v1/me/**` and every statement filters `user_id`, as in
  `ManageSessions`. (7) The endpoints have no business-rule conflict; the fifth case tested is the repeated mark (204).
- C frontend: `features/notifications` (`types.ts` aliases `NotificationView`, `NotificationPage`, `UnreadCount`,
  `MarkedCount` and the `listMyNotifications` query; `api.ts` with `notificationKeys` and `useMyNotifications`,
  `useUnreadNotificationCount` (`refetchInterval` 60 s, not in a hidden tab, again on window focus, disabled for a
  Guest), `useMarkNotificationRead`, `useMarkAllNotificationsRead`, both invalidating every `notifications` key;
  `link.ts` `isSiteLink`; `components/NotificationItem` (one row as a button: plain-text title, time in the viewer's
  zone, "Unread" mark; a click marks an unread row read and follows its `link`), `components/NotificationBell`
  (badge with "99+" above 99, disclosure button with `aria-expanded`/`aria-controls`, a menu with the latest 10,
  "Mark all as read", "See all"; Escape closes and returns the focus, a click outside closes);
  `pages/NotificationsPage` at `/account/notifications` (20 per page, "Unread only" filter, "Mark all as read", empty
  and error states). The bell sits in the `PublicLayout` header beside the account menu; the account menu has a
  "Notifications" item. No new error code.
- Tests (C): `NotificationBell.test.tsx` (Guest: nothing rendered and nothing requested; badge; "99+"; latest rows as
  plain text; mark one and follow the link; a read row follows without a request; `404` on mark one still follows the
  link and refreshes the count; mark all; Escape and focus return; "See all"), `NotificationsPage.test.tsx` (first page
  and title, unread filter, next page, mark one, mark all, load error), `link.test.ts`.
- Verified 2026-12-11 (frontend, Linux cloud machine): `corepack pnpm format:check`, `lint`, `typecheck`, `test` (54
  files, 321 tests), `build` with the bundle check green (the bell is in the entry chunk and imports no admin, journal
  or editor code).
- Deviations (C): (8) One bell in the `PublicLayout` header instead of one per layout: `AccountLayout` and `AdminLayout`
  render inside `PublicLayout` (router), so a bell in each would show twice. (9) The menu is a disclosure panel of our
  own, not an antd `Dropdown`, so its rows are buttons in the page's tab order and Escape returns the focus. (10) A click
  on a row follows the link at once and does not wait for the mark-read call; a failed call (a `404` for a row that is
  gone included) only refreshes the count and the lists. (11) The frontend checks the link again (`isSiteLink`) before it
  navigates. (12) "Mark all as read" on the page returns to the first page (with the unread filter the later pages are
  empty afterwards).
