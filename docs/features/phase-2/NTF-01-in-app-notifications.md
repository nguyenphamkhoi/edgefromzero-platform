# NTF-01 — In-app notifications

| | |
|---|---|
| Phase | 2 — Community |
| Module | notification (+ identity facade, frontend) |
| Status | Planned |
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

- [ ] Bell with unread count (polled every 60 s), list, mark one or all read; types: reply to watched thread, mention, accepted answer, report outcome, moderation queue (staff), rule alert (Phase 3), weekly review due (Phase 3); own rows only (`404` otherwise)
- [ ] Types are the enum `NotificationType`: `REPLY_IN_WATCHED`, `MENTION`, `ANSWER_ACCEPTED`, `REPORT_OUTCOME`, `MODERATION_QUEUE`, `RULE_ALERT`, `WEEKLY_REVIEW_DUE`; the last two are reserved (nothing writes them in Phase 2); `NEW_POST` is a preference only and never a row (plan decision 10) (derived)
- [ ] Application API `Notifications.notify(Set<UUID> recipients, NotificationType type, String title, String link, UUID sourceEventId)`: one row per recipient, in the caller's transaction (`Propagation.MANDATORY`), `INSERT … ON CONFLICT (user_id, source_event_id, type) DO NOTHING`, returns the rows written; delivering the same event twice writes nothing more (derived)
- [ ] `title` is plain text (at most 200 characters, longer is cut with an ellipsis); `link` is a site-relative path starting with `/` (never an absolute URL, never `//`), refused with `IllegalArgumentException` otherwise, so the bell cannot become an open redirect (derived)
- [ ] Marking read is one conditional `UPDATE … WHERE id = ? AND user_id = sub`; `read-all` touches only the caller's unread rows; both idempotent (derived)
- [ ] The unread count and the list read only `user_id = sub`; the list uses the index (`user_id`, `read_at`, `created_at DESC`), no N+1 (derived)
- [ ] Job `notification.notification-cleanup` (daily 03:50 UTC, cron from `platform.notification.notification-cleanup-cron`, disabled in tests) deletes rows older than 180 days in batches of 1000; idempotent (derived)
- [ ] `notification.account-deletion` (Phase 1 subscriber on `identity.user.deleted`) also deletes the account's notifications; `NotificationDataExporter` adds the member's notifications to `notification.json` (plan decision 33) (derived)
- [ ] Hand-over to NTF-04: `notify` keeps this signature; NTF-04 adds the channel decision inside it. Until then every type is written as a row (derived)
- [ ] (slice B, hand-over to NTF-04 and NTF-06, both wave 2) `identity.facade.MemberContacts.emailsOf(Set<UUID>)` returns `Map<UUID, String>` for accounts that are `ACTIVE`, with a verified email and without an active Ban only; at most 500 ids per call (more is an `IllegalArgumentException`); for notification emails only (ADR 0031); unit and integration tests for each exclusion (derived, plan decision 42)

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
