# ADM-04 — Moderation workspace

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ identity, frontend) |
| Status | Planned |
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
| GET | `/api/v1/admin/moderation/hidden?page&size&targetType&q` (`listHiddenContent`) | `MODERATION_QUEUE` | — | `200` page of `{targetType, targetId, number, snippet, authorHandle, openReports, hiddenSince}` | `400`, `403` |
| GET | `/api/v1/admin/sanctions/mutes?page&size&q` (`listActiveMutes`) | `SANCTION_VIEW` | — | `200` page of `{userId, handle, displayName, reason, until, issuedBy, issuedAt}`, soonest end first | `400`, `403` |

Restore and lift reuse FRM-08's restore endpoints and IDN-16's `DELETE /api/v1/admin/users/{id}/mute` (`USER_MUTE`).

## 3. Rules and acceptance criteria

- [ ] The FRM-12 queue, hidden content, muted members, with filters and bulk dismiss; Moderators and Administrators
- [ ] Queue filters (AND-combined): reason (`SPAM`, `ABUSE`, `OFF_TOPIC`, `OTHER`, matches any open report), `targetType`, `kind` (`REPORT` or FRM-14's `PENDING_APPROVAL`), `minReports`, `from` and `to` on the first report time; sort oldest first (default) or most reported; every parameter validated, page size at most 100 (derived)
- [ ] Bulk dismiss: up to 50 targets; each target runs FRM-12's `DISMISS` decision in its own transaction (its audit entry and `forum.report.decided` event each; no summary entry), so one failure does not undo the others; a target already decided, absent or a pending-approval item is reported in `skipped` with its code and the rest proceed; the response is `200` even when some are skipped (derived)
- [ ] Hidden list: threads and replies in status `HIDDEN` (never `PENDING_APPROVAL`, never soft-deleted), newest hidden first (the hide is the last change, `updated_at`), with an `openReports` count, the author through one batched `MemberDirectory` call, snippet from `body_text` at most 200 characters; filters `targetType` and a text search `q` (ILIKE over title and text, at most 100 characters) (derived)
- [ ] Muted list (identity): active Mutes only (`lifted_at IS NULL AND (until IS NULL OR until > now)`), live accounts, paged, `q` over handle and display name; the reason and issuer are shown to staff only (same rule as IDN-16) (derived)
- [ ] Unlifted rows disappear after restore or lift without reloading the other tabs' data (query invalidation) (derived)
- [ ] (hand-over from FRM-08) restoring from the hidden list calls FRM-08's restore and the content is visible to Guests again, audit `thread.restored` or `reply.restored`; a test hides, lists, restores and re-reads the public thread
- [ ] (hand-over from FRM-12) the queue list, item and decision are FRM-12's; this feature only adds the filters, sort and bulk call; a test runs a filtered page against 3 reported targets and a bulk dismiss over 2 of them plus one already decided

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
