# FRM-12 — Reports and moderation queue

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ identity, notification, frontend) |
| Status | Planned |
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

- [ ] Report a thread, reply or member with a reason (spam, abuse, off-topic, other + text); one open report per member per target; 3 reports from trust level ≥ 2 hide the target pending review; queue for Moderators: dismiss, hide, delete, mute the author, ban request to Admins; the reporter is told the outcome
- [ ] `text` is plain text, at most 500 characters, required for `OTHER`; reporting your own content or yourself → `409 REPORT_OWN_TARGET`; a Mute does not stop reporting; at most 10 reports per Member per hour, counted from their own rows (plan decision 22) → `429` (derived)
- [ ] One open report per reporter and target: partial unique index `reports_open_uq`, its violation translated by name into `REPORT_ALREADY_OPEN` (derived)
- [ ] Auto-hide: after inserting, count the open reports of the target whose reporters have trust level ≥ 2 (`MemberDirectory.find`, one batched call); at 3 a thread or reply is hidden through FRM-08's hide operation with actor `system` (audit `thread.hidden` / `reply.hidden`, `after {reason: "reports"}`), this report gets `hid_target = true`, and `forum.report.created` carries `hidden: true`. A Member target is never auto-hidden. Tests set levels directly (the nightly levels come with IDN-15) (derived)
- [ ] Decision closes every open report of the target in one transaction by one conditional `UPDATE … WHERE status = 'OPEN'`: `DISMISS` → `DISMISSED`, the others → `UPHELD`, with `decided_by`, `decided_at`, `decision`; two Moderators at once: one `200`, one `409 REPORTS_ALREADY_DECIDED` (multi-thread test) (plan decision 20)
- [ ] `DISMISS` restores the target through FRM-08's restore only when one of its reports has `hid_target` and it is still `HIDDEN`; content a Moderator hid separately stays hidden. `HIDE` hides, `DELETE` soft-deletes (a thread first post deletes the thread), `MUTE_AUTHOR` hides the target and requires an active Mute of its author read through `MemberDirectory` (the Moderator mutes first through identity's `POST /api/v1/admin/users/{id}/mute`; forum never calls identity's write) else `409 AUTHOR_NOT_MUTED`. A Member target allows only `DISMISS` and `MUTE_AUTHOR`; `HIDE` and `DELETE` on it, or any author-based decision on a system thread (no author) → `409 DECISION_NOT_ALLOWED` (derived)
- [ ] `banRequest: true` is allowed with every decision but `DISMISS` (`400` otherwise); it only sets the event flag, the Ban stays an Administrator's act (glossary: Ban request) (derived)
- [ ] Events (no report text): `forum.report.created` `{reportId, targetType, targetId, hidden}` per report; `forum.report.decided` `{targetType, targetId, decision, banRequested, reporterIds, decidedBy}` with `decision` `DISMISSED`/`HIDDEN`/`DELETED`/`AUTHOR_MUTED`, both through `OutboxPublisher`; audit `report.decided` (actor the Moderator, target the content, `after {decision, banRequested, closedReports}`) (derived)
- [ ] Identity slice: `MemberDirectory.staffWith(Role)` returns the ids of live, unbanned accounts holding the role; notification asks for `MODERATOR` and `ADMIN` (plan, slice B) (derived)
- [ ] Notification subscribers: `notification.moderation-queue` on `forum.report.created` → `MODERATION_QUEUE` to every Moderator and Administrator, link `/admin/moderation?target=<type>:<id>`, skipped when the recipient already has an unread row with that link, unless the report hid the target (flood control); `notification.report-outcome` on `forum.report.decided` → `REPORT_OUTCOME` to each of `reporterIds` ("Your report about <title or handle> was reviewed: no action / content hidden / content removed / action taken against the author"), and with `banRequested` a `MODERATION_QUEUE` row "Ban requested for @handle" to the Administrators; both idempotent by event id (derived)
- [ ] Queue item `kind` is a field from the start (`REPORT` now); FRM-14 adds `PENDING_APPROVAL` items to the same list and endpoints (derived)
- [ ] (hand-over from FRM-08) hide and restore are FRM-08's application operations, called here, not re-implemented; a test hides by 3 reports and restores by dismissal and reads the audit entries of both
- [ ] (hand-over from NTF-01) both subscribers write through `Notifications.notify` with the event id as source; a second delivery writes no row
- [ ] The `forum.account-deletion` subscriber deletes the account's open reports filed; `forum.json` lists reports the Member filed (reason, text, status); decided reports about the Member's content stay (derived)
- [ ] Gives FRM-13: `ReportStore.upheldAgainst(Set<UUID> authorIds)` counts upheld decisions on their content (derived)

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
