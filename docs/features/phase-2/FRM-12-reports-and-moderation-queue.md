# FRM-12 — Reports and moderation queue

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ identity, notification, frontend) |
| Status | Done |
| Depends on | FRM-08, NTF-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-12 |

Slices: A forum · B identity · B2 notification · C frontend

## 1. Goal

A Member reports a thread, a reply or a Member; enough reports from trusted Members hide the target at once; Moderators decide in a queue,
and the reporters learn the outcome.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/forum/reports` (`reportContent`) | `FORUM_PARTICIPATE` | `{targetType: THREAD\|REPLY\|MEMBER, targetId, reason: SPAM\|ABUSE\|OFF_TOPIC\|OTHER, text?}` | `201 {id}` | `400 VALIDATION_FAILED`, `404 NOT_FOUND` (absent, hidden or not visible), `409 REPORT_ALREADY_OPEN`, `409 REPORT_OWN_TARGET`, `429 RATE_LIMITED` |
| GET | `/api/v1/admin/moderation/queue?page&size&targetType` (`listModerationQueue`) | `MODERATION_QUEUE` | — | `200` page of items `{kind: REPORT, targetType, targetId, snippet, authorHandle, reportCount, reasons, hidden, firstReportedAt}`, oldest first | `403` |
| GET | `/api/v1/admin/moderation/queue/{targetType}/{targetId}` (`getModerationQueueItem`) | `MODERATION_QUEUE`; reporters and report text need `REPORT_READ` | — | `200` target content and open reports | `403`, `404` |
| POST | `/api/v1/admin/moderation/queue/{targetType}/{targetId}/decision` (`decideReports`) | `FORUM_MODERATE` (`mfa: true`) | `{decision: DISMISS\|HIDE\|DELETE\|MUTE_AUTHOR, banRequest?: boolean}` | `200 {decision, closedReports}` | `400`, `403`, `404`, `409 REPORTS_ALREADY_DECIDED`, `409 DECISION_NOT_ALLOWED`, `409 AUTHOR_NOT_MUTED` |

## 3. Rules and acceptance criteria

- [x] Report a thread, reply or member with a reason (spam, abuse, off-topic, other + text); one open report per member per target; 3 reports from trust level ≥ 2 hide the target pending review; queue for Moderators: dismiss, hide, delete, mute the author, ban request to Admins; the reporter is told the outcome
- [x] `text` is plain text, at most 500 characters, required for `OTHER`; reporting your own content or yourself → `409 REPORT_OWN_TARGET`; a Mute does not stop reporting; at most 10 reports per Member per hour, counted from their own rows (plan decision 22) → `429` (derived)
- [x] One open report per reporter and target: partial unique index `reports_open_uq`, its violation translated by name into `REPORT_ALREADY_OPEN` (derived)
- [x] Auto-hide: after inserting, count the open reports of the target whose reporters have trust level ≥ 2 (`MemberDirectory.find`, one batched call); at 3 a thread or reply is hidden through FRM-08's hide operation with actor `system` (audit `thread.hidden` / `reply.hidden`, `after {reason: "reports"}`), this report gets `hid_target = true`, and `forum.report.created` carries `hidden: true`. A Member target is never auto-hidden. Tests set levels directly (the nightly levels come with IDN-15) (derived)
- [x] Decision closes every open report of the target in one transaction by one conditional `UPDATE … WHERE status = 'OPEN'`: `DISMISS` → `DISMISSED`, the others → `UPHELD`, with `decided_by`, `decided_at`, `decision`; two Moderators at once: one `200`, one `409 REPORTS_ALREADY_DECIDED` (multi-thread test) (plan decision 20)
- [x] `DISMISS` restores the target through FRM-08's restore only when one of its reports has `hid_target` and it is still `HIDDEN`; content a Moderator hid separately stays hidden. `HIDE` hides, `DELETE` soft-deletes (a thread first post deletes the thread), `MUTE_AUTHOR` hides the target and requires an active Mute of its author read through `MemberDirectory` (the Moderator mutes first through identity's `POST /api/v1/admin/users/{id}/mute`; forum never calls identity's write) else `409 AUTHOR_NOT_MUTED`. A Member target allows only `DISMISS` and `MUTE_AUTHOR`; `HIDE` and `DELETE` on it, or any author-based decision on a system thread (no author) → `409 DECISION_NOT_ALLOWED` (derived)
- [x] `banRequest: true` is allowed with every decision but `DISMISS` (`400` otherwise); it only sets the event flag, the Ban stays an Administrator's act (glossary: Ban request) (derived)
- [x] Events (no report text): `forum.report.created` `{reportId, targetType, targetId, hidden}` per report; `forum.report.decided` `{targetType, targetId, decision, banRequested, reporterIds, decidedBy}` with `decision` `DISMISSED`/`HIDDEN`/`DELETED`/`AUTHOR_MUTED`, both through `OutboxPublisher`; audit `report.decided` (actor the Moderator, target the content, `after {decision, banRequested, closedReports}`) (derived)
- [x] Identity slice: `MemberDirectory.staffWith(Role)` returns the ids of live, unbanned accounts holding the role; notification asks for `MODERATOR` and `ADMIN` (plan, slice B) (derived)
- [x] Notification subscribers: `notification.moderation-queue` on `forum.report.created` → `MODERATION_QUEUE` to every Moderator and Administrator, link `/admin/moderation?target=<type>:<id>`, skipped when the recipient already has an unread row with that link, unless the report hid the target (flood control); `notification.report-outcome` on `forum.report.decided` → `REPORT_OUTCOME` to each of `reporterIds` ("Your report about <title or handle> was reviewed: no action / content hidden / content removed / action taken against the author"), and with `banRequested` a `MODERATION_QUEUE` row "Ban requested for @handle" to the Administrators; both idempotent by event id (derived)
- [x] Queue item `kind` is a field from the start (`REPORT` now); FRM-14 adds `PENDING_APPROVAL` items to the same list and endpoints (derived)
- [x] (hand-over from FRM-08) hide and restore are FRM-08's application operations, called here, not re-implemented; a test hides by 3 reports and restores by dismissal and reads the audit entries of both
- [x] (hand-over from NTF-01) both subscribers write through `Notifications.notify` with the event id as source; a second delivery writes no row
- [x] The `forum.account-deletion` subscriber deletes the account's open reports filed; `forum.json` lists reports the Member filed (reason, text, status); decided reports about the Member's content stay (derived)
- [x] Gives FRM-13: `ReportStore.upheldAgainst(Set<UUID> authorIds)` counts upheld decisions on their content (derived)

## 4. Data and events

Migration `V202612121100__forum_reports.sql` (DATABASE §6): `reports` (S): `target_type`, `target_id`, `reporter_id`, `reason`, `text VARCHAR(500)`, `status` (`OPEN`/`UPHELD`/`DISMISSED`), `decided_by`, `decided_at`,
`decision`, plus `hid_target BOOLEAN NOT NULL DEFAULT false` (not in DATABASE yet: add it); checks on the enums; `reports_open_uq` partial unique (`target_type`, `target_id`, `reporter_id`) where `status = 'OPEN'`;
index (`status`, `created_at`), (`target_type`, `target_id`). Publishes `forum.report.created`, `forum.report.decided` (v1, ARCHITECTURE §6.4 rows exist); subscribed by the two notification subscribers. Reads `MemberDirectory`.

## 5. Security

Reporter identity and text are visible only with `REPORT_READ`; the reporter is never shown to the author (events and notifications name the reporter only to themselves). Decisions need `mfa: true` through `FORUM_MODERATE`;
hidden content is `404` to non-staff. A report on content the reporter cannot see answers `404`. Audit `report.decided`, `thread.hidden`, `reply.hidden`, `thread.deleted`, `reply.deleted`. No report text in events, logs or notifications.

## 6. Frontend

Public group: `ReportDialog` (reason radios, text area, labelled, focus trapped and returned) opened from a "Report" action on the thread, each reply and the member page; success text "Thanks, a Moderator will look at it". Admin group (`features/moderation`): `/admin/moderation`
(menu item gated `<Can perm="MODERATION_QUEUE">`): the queue table, a detail drawer with the content and reports, decision buttons (mute opens the identity mute dialog first), "Request a ban" checkbox. ADM-04 turns the page into tabs. Tests for the dialog and the decision flow.

## 7. Result

Slices A, B, B2 (backend) and C (frontend) built.

**Slice A — forum.** Migration `V202612121100__forum_reports.sql` (`forum.reports` with `hid_target`, the enum checks,
`reports_open_uq`, the two planned indexes and `reports_reporter_idx` for the hourly limit, the export and the erasure).
Package `forum.report`: domain rules (`ReportText`, `ReportDecision.checkBanRequest` / `checkTarget`, `AutoHide`,
`ReportLimit`), application `FileReports.reportContent`, `ModerationQueue.listModerationQueue` /
`getModerationQueueItem`, `DecideReports.decideReports`, `ReportExport`, `ReportAudit`; `JdbcReportStore` with
`upheldAgainst` for FRM-13; controllers `ReportController` and `ModerationQueueController` (operation ids as in §2).
FRM-08's `ForumModeration` gains `delete(target, actor)` (audit `thread.deleted` / `reply.deleted`, `before {status}`,
`after {deleted: true}`), with `ThreadStore.markDeleted` and `Reply.deleteByModerator`. `ForumMemberErasure` deletes the
account's open reports; `forum.json` gains `reports` (target type, reason, text, status, filed at). New facade
`forum.facade.ReportTargets.threadOf(targetType, targetId)` for the notification titles and links.

**Slice B — identity.** `MemberDirectory.staffWith(String role)`: live (`status <> 'DELETED'`), unbanned holders of the role.

**Slice B2 — notification.** `ModerationQueueSubscriber` (`notification.moderation-queue`) and `ReportOutcomeSubscriber`
(`notification.report-outcome`) through `ReportNotifications`; flood control through
`NotificationStore.withUnreadLink`.

**Checks** (Testcontainers PostgreSQL): `./mvnw -B clean verify -Dmodule=forum` 234 unit + 144 IT green (new
`ReportRulesTest` 9, `ForumModerationDeleteTest`, `ReportsIT` 26 incl. the two-Moderator race and the double delivery of
the account deletion); `-Dmodule=identity` 628 + 208 green (`MemberDirectoryIT` +1); `-Dmodule=notification` 184 + 110
green (`ReportSubscribersIT` 6, each subscriber delivered twice); `spotless:check` clean; `sh scripts/gen-api.sh` regenerated
`frontend/src/shared/types/api.ts`; five lines added to `errorMessages.ts`.

**Deviations and decisions**

1. `staffWith` takes the role name (`"MODERATOR"`, `"ADMIN"`), not identity's `Role` enum: a facade exposes no domain
   type; an unknown name is an `IllegalArgumentException`.
2. A new facade `forum.facade.ReportTargets` gives notification the Thread's title, number, slug, Reply number,
   visibility and author, whatever the status (no existing facade reads hidden content).
3. Thread deletion is a soft delete through `ThreadStore.markDeleted` (the first post stays in the row, as FRM-08 keeps
   hidden content); a Reply deletion clears its body as an author's deletion does, recounts the Thread and clears an
   accepted answer.
4. `DELETE` on a Discussion thread (FRM-11's per-post thread) and `banRequest` on a system thread → `409
   DECISION_NOT_ALLOWED`. `HIDE` / `MUTE_AUTHOR` on content already hidden and `DELETE` on content already deleted change
   nothing but still close the reports.
5. A decision on a target never reported → `404 NOT_FOUND`; reported but none open → `409 REPORTS_ALREADY_DECIDED`.
6. The response's `decision` echoes the request value; the event carries the outcome (`DISMISSED` …); the audit's
   `after.decision` is the request value. The audit target type of a Member report is `user`.
7. `OTHER` without text and text over 500 characters → `400 VALIDATION_FAILED`; a hidden, pending, deleted or absent
   target → common `404 NOT_FOUND`. Order of checks: text, hourly limit, target, own target, open report.
8. `Retry-After` counts from the oldest report in the hour window. The queue snippet of a Member target is the display
   name; a Thread's is its title, a Reply's the first 200 characters of its text.
9. Notification wording: titles "New report about X" / "Hidden by reports, waiting for review: X", X the Thread title,
   "a reply in <title>" or "@handle"; the reporter's link is the Thread (`#reply-n`) while visible, the profile for a
   Member, `/forum` otherwise; the ban request row links `/admin/users/<id>`.

**Docs applied** (slice C): ARCHITECTURE §6.1 — `MemberDirectory.staffWith(role name)` built, and a row for
`forum.facade.ReportTargets` (consumer notification); §6.4 `<module>.audit.recorded` — forum gains `report.decided`,
`thread.deleted`, `reply.deleted`. GLOSSARY: no new term (Report, Moderation queue, Report decision and Ban request
exist).

**Slice C — frontend.** Public: `features/forum/report` (`useReportContent`, `reportSchema`, `ReportDialog`,
`ReportButton`): a "Report" button on the thread's first post, on each reply (not on deleted or hidden ones) and on the
member page, for holders of `FORUM_PARTICIPATE` and never on their own content or profile; the dialog has the four
reasons as a labelled radio group, a labelled text area (500 characters, required for Other), the API error in an alert
and, on success, "Thanks, a Moderator will look at it."; the Ant Design modal keeps the focus inside, and the button
takes it back on close. Admin chunk: `features/admin/moderation` (`useModerationQueue`, `useModerationQueueItem`,
`useDecideReports`, `ModerationQueuePage`, `QueueItemDrawer`, `ReportDecisionPanel`) at `/admin/moderation`, menu item
"Moderation" gated by `MODERATION_QUEUE`: the queue table (type filter, 20 a page, oldest first), a drawer with the
content (`RichTextView`), the open Reports (reporter and text when the API gives them) and, behind
`<Can perm="FORUM_MODERATE">`, Dismiss, Hide, Delete (confirmed), Mute author and "Request a ban"; `?target=<type>:<id>`
(the notification link) opens the drawer. `SanctionDialog` (IDN-16) gains an optional `onSanctioned`.

**Backend change forced by the frontend.** No response gave the UUID a Report needs: `ThreadView`, `ReplyView` and
identity's `PublicProfile` gain `id` (first component; the forum already shows member ids as `ThreadAuthor.id`).
`ReportsIT` +1 (the thread and reply pages give the ids), `ProfileControllerTest` asserts `$.id`.

**Checks (slice C):** `./mvnw -B clean verify -Dmodule=forum` 234 unit + 145 IT green; `-Dmodule=identity` 628 + 208
green; `spotless:apply` + `spotless:check` clean; `sh scripts/gen-api.sh` regenerated `api.ts`; frontend
`pnpm install --frozen-lockfile`, `format:check`, `lint`, `typecheck`, `test` (114 files, 645 tests; new
`ReportButton.test` 5, `schemas.test` 4, `ThreadReports.test` 3, `MemberReport.test` 2, `ModerationQueuePage.test` 9),
`build` with the bundle check green.

**Deviations and decisions (slice C)**

10. The admin pages live in `features/admin/moderation`, not `features/moderation`: only `src/features/admin` lands in
    the `admin` chunk that the bundle check keeps out of the public side.
11. Thread, Reply and public profile responses carry `id` (see above): the API of §2 takes `targetId`, and no read gave
    it.
12. The Report button hides for guests, members without `FORUM_PARTICIPATE`, the owner, and on hidden or deleted
    content (the API answers `404` there); a system thread can be reported.
13. "Mute author" decides at once when the author is muted already; otherwise "Mute author…" (shown with `USER_MUTE`)
    opens IDN-16's mute dialog and sends `MUTE_AUTHOR` once the mute is saved. "Request a ban" disables Dismiss and is
    disabled without an author; it is sent only with the other decisions.
14. A decision closes the drawer and shows "Decision saved: N reports closed."; it invalidates the queue and the forum
    queries. A `404` item reads "This item is no longer in the queue."

**Hand-overs:** FRM-13 reads `ReportStore.upheldAgainst(Set<UUID>)` (distinct decisions per author); FRM-14 adds a
`QueueItemKind` value and its rows to `ModerationQueue`.

**Integration notes** (forum group branch, on FRM-07, FRM-08, FRM-06, FRM-02, FRM-15, FRM-09 and the lead's FRM-10,
FRM-05, CMS-09, CMS-11, NTF-05/07/08):

- `ForumMemberErasure` deletes subscriptions and settings (FRM-10), Mentions (FRM-05), read states and visit data
  (FRM-15) and the open Reports filed; its constructor takes every store. `ForumDataExporter` writes `threads`,
  `replies`, `subscriptions`, `settings`, `reactions`, `activity`, `readThreads` and `reports`.
- `ThreadView` and `ReplyView` keep FRM-06's `reactions`, FRM-02's `tags` and FRM-15's `firstUnread` and gain `id`;
  `MemberDirectory` keeps FRM-05's `findByHandles` beside `staffWith` (every test double implements both).
- A Moderator's `DELETE` of a Reply now also forgets its revisions (FRM-09: a deleted Reply's history goes with its
  body, as an author's deletion does): `ForumModeration` takes `EditHistory` and calls `forgetReply` in the same
  transaction (`ForumModerationDeleteTest` checks it). FRM-15 keeps read positions on a deletion (it forgets them only
  with the account), so a deleted Reply only drops out of the Unread counts. A deleted or hidden Thread or Reply stays out
  of the newer reads through their existing visibility checks (`JdbcThreadStore.VISIBLE` in CMS-09 search, the sitemap
  and the Tag counts; Reactions answer `404` on a hidden or deleted post).
- `sh scripts/gen-api.sh` regenerated `api.ts`; `errorMessages.ts` keeps the newsletter, Reaction and Report codes.
- Checks after the integration: `./mvnw -B clean verify -Dmodule=forum` 354 unit + 227 IT, `-Dmodule=identity` 628 +
  221, `-Dmodule=notification` 268 + 156, all green; `spotless:check` clean; frontend `format:check`, `lint`,
  `typecheck`, `test` (133 files, 745 tests) and `build` with the bundle check green.
