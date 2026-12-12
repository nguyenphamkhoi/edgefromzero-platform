# ADM-04 — Moderation workspace

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ identity, frontend) |
| Status | Done |
| Depends on | FRM-08, FRM-12 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, ADM-04 |

Slices: A forum · B identity · C frontend

## 1. Goal

Moderators and Administrators work from one page: the report queue with filters and bulk dismissal, the list of hidden content with a restore button,
and the list of muted Members with a lift button.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/moderation/queue` (FRM-12's `listModerationQueue`) | `MODERATION_QUEUE` | adds `reason`, `kind`, `minReports`, `from`, `to`, `sort=oldest\|mostReported` | `200` page | `400 VALIDATION_FAILED`, `403` |
| POST | `/api/v1/admin/moderation/queue/dismiss` (`dismissReportsInBulk`) | `FORUM_MODERATE` (`mfa: true`) | `{targets: [{targetType, targetId}]}`, 1–50 | `200 {dismissed, skipped: [{targetType, targetId, code}]}` | `400 VALIDATION_FAILED`, `403` |
| GET | `/api/v1/admin/moderation/hidden?page&size&targetType&q` (`listHiddenContent`) | `MODERATION_QUEUE` | — | `200` page of `{targetType, targetId, number, replyNumber, snippet, authorHandle, openReports, hiddenSince}` | `400`, `403` |
| GET | `/api/v1/admin/sanctions/mutes?page&size&q` (`listActiveMutes`) | `SANCTION_VIEW` | — | `200` page of `{userId, handle, displayName, reason, until, issuedBy, issuedAt}`, soonest end first | `400`, `403` |

Restore and lift reuse FRM-08's restore endpoints and IDN-16's `DELETE /api/v1/admin/users/{id}/mute` (`USER_MUTE`).

## 3. Rules and acceptance criteria

- [x] The FRM-12 queue, hidden content, muted members, with filters and bulk dismiss; Moderators and Administrators
- [x] Queue filters (AND-combined): reason (`SPAM`, `ABUSE`, `OFF_TOPIC`, `OTHER`, matches any open report), `targetType`, `kind` (`REPORT` or FRM-14's `PENDING_APPROVAL`), `minReports`, `from` and `to` on the first report time; sort oldest first (default) or most reported; every parameter validated, page size at most 100 (derived)
- [x] Bulk dismiss: up to 50 targets; each target runs FRM-12's `DISMISS` decision in its own transaction (its audit entry and `forum.report.decided` event each; no summary entry), so one failure does not undo the others; a target already decided, absent or a pending-approval item is reported in `skipped` with its code and the rest proceed; the response is `200` even when some are skipped (derived)
- [x] Hidden list: threads and replies in status `HIDDEN` (never `PENDING_APPROVAL`, never soft-deleted), newest hidden first (the hide is the last change, `updated_at`), with an `openReports` count, the author through one batched `MemberDirectory` call, snippet from `body_text` at most 200 characters; filters `targetType` and a text search `q` (ILIKE over title and text, at most 100 characters) (derived)
- [x] Muted list (identity): active Mutes only (`lifted_at IS NULL AND (until IS NULL OR until > now)`), live accounts, paged, `q` over handle and display name; the reason and issuer are shown to staff only (same rule as IDN-16) (derived)
- [x] Unlifted rows disappear after restore or lift without reloading the other tabs' data (query invalidation) (derived)
- [x] (hand-over from FRM-08) restoring from the hidden list calls FRM-08's restore and the content is visible to Guests again, audit `thread.restored` or `reply.restored`; a test hides, lists, restores and re-reads the public thread
- [x] (hand-over from FRM-12) the queue list, item and decision are FRM-12's; this feature only adds the filters, sort and bulk call; a test runs a filtered page against 3 reported targets and a bulk dismiss over 2 of them plus one already decided

## 4. Data and events

No migration expected (reserved prefix `V2026121221`); an index on `reports` (`status`, `created_at`) exists from FRM-12. Forum reads its own tables; identity reads `sanctions` and `users`. Events: only those FRM-12 and FRM-08 publish per dismissal or restore.
Boundaries: forum never reads identity tables (the author and mute facts come from `MemberDirectory`); the muted list lives in identity because Sanctions are its data.

## 5. Security

Reads need `MODERATION_QUEUE` or `SANCTION_VIEW`, actions need `FORUM_MODERATE` or `USER_MUTE` and a second factor; Members and Authors get `403`. Hidden content, reporters and mute reasons are staff data and are not in any public answer. Every state change keeps its own audit entry (`report.decided`, `thread.restored`, `reply.restored`, `user.unmuted`).
Bulk size is capped at 50 and the endpoint is under the general request limiter.

## 6. Frontend

Admin group, `features/moderation`: `/admin/moderation` becomes three tabs, Queue, Hidden, Muted (`?tab=`), the tab and filters kept in the URL query. Queue: filter bar, row checkboxes with "Select page", "Dismiss selected" (confirmation dialog with the count, a result summary listing the skipped).
Hidden: filter bar, "Restore" per row. Muted: search, "Lift mute" per row (IDN-16's endpoint). Tabs follow the ARIA tab pattern (arrow keys), tables have captions, checkboxes labels. The menu item stays gated by `MODERATION_QUEUE`; the Muted tab only for `SANCTION_VIEW`. Component tests for filters, bulk dialog and tabs.

## 7. Result

**Slice B (identity).** `GET /api/v1/admin/sanctions/mutes` (`MuteListController.listActiveMutes`, `Cache-Control: no-store`)
calls `ListActiveMutes.list` (`@PreAuthorize("hasAuthority('SANCTION_VIEW')")`, a staff permission, so only a token with
`mfa: true` carries it; a Member gets `403 FORBIDDEN`, a staff token without a second factor `403 MFA_REQUIRED`). It answers `{items, page, size,
total}` of `ActiveMute {userId, handle, displayName, reason, until, issuedBy, issuedAt}`; `size` 1–100 (default 25), `page`
0 or more, `q` trimmed, at most 100 characters (a blank `q` lists all), anything else `400 VALIDATION_FAILED`.
`JdbcSanctionStore` (new port `ActiveMuteStore`) reads `sanctions` joined to `users`: kind `MUTE`, active (`lifted_at IS
NULL AND (until IS NULL OR until > ?)` with now from the application's `Clock`), `users.status <> 'DELETED'`, `q` as
`ILIKE` (wildcards escaped) over handle and display name; order `until ASC NULLS LAST, id ASC` (soonest end first, UUID v7
ids keep ties in issue order). Decisions: `issuedBy` is the issuer's handle, the same join IDN-16's `SanctionView` uses
(the raw `issued_by` value, an account id or `system`, when it names no live account), and `issuedAt` is the sanction's
`created_at`; no index and no migration (active Mutes are few, and `sanctions_active_uq` already narrows by `lifted_at`).
Deviation: an open-ended Mute cannot exist (`sanctions_mute_until_chk`), so the `NULLS LAST` rule is kept only for safety
and has no test. Lifting stays IDN-16's `DELETE /api/v1/admin/users/{id}/mute`. Tests: `MuteListIT` (active vs lifted vs
expired, deleted account excluded, order, case-insensitive `q` over handle and display name, paging, `400` bounds, `403`
for a Member and a Moderator without `mfa`, `401` without a token, a Moderator's success) and `ListActiveMutesTest`.

**Slice A (forum).** `listModerationQueue` (FRM-12's controller) takes `targetType`, `kind` (`REPORT`,
`PENDING_APPROVAL`), `reason`, `minReports`, `from`, `to` (ISO-8601 instants) and `sort` (`oldest` default,
`mostReported`) into `QueueFilter`, AND-combined in `JdbcReportStore`: `targetType` in the grouped `WHERE`, `reason` as
`HAVING bool_or(reason = ?)`, `minReports` as `HAVING count(*) >= ?`, `from` (inclusive) and `to` (exclusive) on the first
open Report (`min(created_at)`) or, for a pending post, its creation; `kind` picks the parts of the `UNION ALL`, and a
`reason` or `minReports` filter leaves the pending posts out (they have no Reports). `mostReported` orders by the open
Reports descending, then FRM-12's order (first Report, kind, type, id). Items and decisions are FRM-12's, unchanged.
`size` above 100, `minReports` below 1, `from` after `to` and an unknown `sort` are `400 VALIDATION_FAILED`; a value that
does not parse as its type (an unknown `reason` or `kind`, a malformed instant) is `400 MALFORMED_REQUEST`, as for every
typed parameter (FRM-12's `targetType`, the audit log's `from`/`to`). `POST /api/v1/admin/moderation/queue/dismiss`
(`dismissReportsInBulk`, `DismissReports`, `FORUM_MODERATE` so a token with `mfa: true`) takes `{targets: [{targetType,
targetId}]}` (1–50, Bean Validation) and calls `DecideReports.decideReports(…, DISMISS, false)` once per target from a
separate bean without a transaction of its own, so each target runs in the decision's own transaction (its
`report.decided` audit entry and `forum.report.decided` event; no summary entry) and a refused target rolls back alone.
It answers `200 {dismissed, skipped: [{targetType, targetId, code}]}`: `dismissed` is the count, `skipped` lists in
request order the targets whose decision raised a business error with that error's code: `REPORTS_ALREADY_DECIDED` (decided
before), `NOT_FOUND` (never reported, absent, or a post that waits for approval, which has no Reports, as FRM-12's
decision answers it); a duplicate target in the list is skipped the second time with `REPORTS_ALREADY_DECIDED`.
`GET /api/v1/admin/moderation/hidden` (`listHiddenContent`, `HiddenContent`, `MODERATION_QUEUE`) reads
`forum.threads`/`forum.replies` with status `HIDDEN`, not soft-deleted (a Reply also not in a soft-deleted Thread), newest
`updated_at` first, and answers `{items, page, size, total}` of `HiddenContentItem {targetType, targetId, number,
replyNumber, snippet, authorHandle, openReports, hiddenSince}`; `size` 1–100 (default 20), `targetType` `THREAD` or `REPLY`
(`MEMBER` is `400 VALIDATION_FAILED`), `q` trimmed, at most 100 characters, `ILIKE` with `%`, `_` and `!` escaped over a
Thread's title and first post text (`first_body_text`) or a Reply's `body_text`. Decisions: the snippet is FRM-12's (a
Thread's title, the first 200 characters of a Reply's `body_text`); `number` is the Thread's number (a Reply's Thread's)
and the added nullable `replyNumber` the Reply's, because FRM-08's restore endpoints address a Reply as
`/threads/{number}/replies/{replyNumber}` (deviation: one field beyond §2); `openReports` is a correlated count over the
page's rows (one query); the authors come from one `MemberDirectory.find` call per page. No migration, no new error code.
Tests: `ModerationWorkspaceIT` (8: the filters, the sort and the window over three reported targets and a pending post;
validation and `403` for a Member, an Author and a Moderator without `mfa` (`MFA_REQUIRED`); a bulk dismissal over two
targets plus one already decided, one absent and one pending, with per-target audit entries and events and no summary
entry; a refused target between two dismissed ones that stay dismissed, including a restore; the FRM-08 hand-over: hide,
list, restore through FRM-08, the Thread and Reply visible to a Guest, `thread.restored`/`reply.restored`; pending and
deleted content not listed, the search escaping wildcards) and `QueueFilterTest`.

**Slice C (frontend).** `/admin/moderation` (`ModerationQueuePage`, still gated by `MODERATION_QUEUE`) is three Ant
Design tabs, Queue, Hidden and Muted, chosen by `?tab=` (`hidden`, `muted`; none for the queue); the Muted tab exists only
for `SANCTION_VIEW`, and `?tab=muted` without it opens the queue. The tab and every filter live in the URL query
(`filters.ts`), each tab with its own keys so a switch keeps the others' filters: the queue `reason`, `targetType`,
`kind`, `minReports`, `from`, `to`, `sort`; the hidden list `hiddenType`, `hiddenQ`; the muted list `muteQ`. A URL value
the server would refuse is left out of the request, and a filter change starts again at the first page. `destroyOnHidden`
mounts only the open tab, so one tab's change never refetches another's list. Queue (`QueueTab`): FRM-12's table, drawer
(`?target=`, now kept beside the filters) and FRM-14's Approve and Reject unchanged, plus `QueueFilterBar` (reason, target
type, kind, at least reports, the first Report's period, sort, Clear filters) and, for `FORUM_MODERATE`, row checkboxes
(labelled `Select <snippet>`; a pending post is not selectable), "Select page", "Clear selection" and "Dismiss selected":
the selection holds across pages up to 50, `BulkDismissDialog` confirms the count, and `BulkDismissSummary` shows the
dismissed count and each skipped target by its snippet with the readable message of its code. Hidden (`HiddenTab`): type
and search (at most 100 characters), the snippet linked to `/forum/t/<number>` (`#reply-<n>` for a reply), "Restore"
(`FORUM_MODERATE`) calling FRM-08's `restoreThread` or `restoreReply`. Muted (`MutedTab`): search, the member linked to
the user page, reason, until, issuer, "Lift mute" (`USER_MUTE`) behind a confirmation. Hooks in `moderation/api.ts`:
`useDismissReportsInBulk` (invalidates the queue and its items), `useHiddenContent`, `useRestoreHidden` (refetches the
hidden list and marks the queue stale without refetching it, plus the forum's keys), `useActiveMutes` and `useLiftMute`,
which wraps IDN-16's `useUnmute` (it refreshes the user pages) and refetches the muted list. Tables have captions; the tabs
follow the ARIA tab pattern of Ant Design (arrow keys move the focus, Enter or Space opens the tab). Decisions:
`useRestoreHidden` is a new hook beside FRM-08's, whose hooks are bound to one thread number at render; the issuer is
shown as the server sends it (a handle, or `system`). No new error code. Tests: `ModerationWorkspace.test.tsx` (14: the
filters into the URL and the request, URL filters on open, Clear filters, bulk dismissal with the count and the skipped
summary, single selection, no selection without `FORUM_MODERATE`, tabs by URL and by keyboard, no Muted tab without
`SANCTION_VIEW`, the hidden filters, restore of a reply and of a thread, lift with the invalidated keys, no Lift without
`USER_MUTE`) and the updated `ModerationQueuePage.test.tsx`.
