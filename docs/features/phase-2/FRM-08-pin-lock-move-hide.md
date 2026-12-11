# FRM-08 — Pin, lock, move, hide

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Planned |
| Depends on | FRM-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-08 |

Slices: A forum · C frontend

## 1. Goal

Moderators pin a Thread, lock it, move it to another Category, and hide or restore a Thread or a Reply; every action is
audited and hidden content leaves every public read.

## 2. API

All under `/api/v1/admin/forum/threads/{number}`, access `FORUM_MODERATE` (`mfa: true`), request body in the Request column.

| Method | Path suffix | Request | Success | Errors (`code`) |
|---|---|---|---|---|
| PUT | `/pin` | `{scope}` (`NONE`/`CATEGORY`/`GLOBAL`) | `200 {thread}` | `400 VALIDATION_FAILED`, `403`, `404 THREAD_NOT_FOUND` |
| PUT | `/lock` | `{locked}` | `200 {thread}` | `400`, `403`, `404 THREAD_NOT_FOUND` |
| PUT | `/category` | `{categoryId}` | `200 {thread}` | `400`, `403`, `404 THREAD_NOT_FOUND`, `404 CATEGORY_NOT_FOUND`, `409 SAME_CATEGORY`, `409 SYSTEM_CATEGORY_PROTECTED` |
| POST | `/hide` | `{reason?}` (3–300 characters) | `200 {thread}` | `400`, `403`, `404`, `409 ALREADY_HIDDEN` |
| POST | `/restore` | — | `200 {thread}` | `403`, `404`, `409 NOT_HIDDEN` |
| POST | `/replies/{replyNumber}/hide` | `{reason?}` | `200 {reply}` | `400`, `403`, `404 REPLY_NOT_FOUND`, `409 ALREADY_HIDDEN` |
| POST | `/replies/{replyNumber}/restore` | — | `200 {reply}` | `403`, `404 REPLY_NOT_FOUND`, `409 NOT_HIDDEN` |

Method names: `setThreadPin`, `setThreadLock`, `moveThread`, `hideThread`, `restoreThread`, `hideReply`, `restoreReply`.

## 3. Rules and acceptance criteria

- [ ] Moderators pin (per category and globally), lock (no new replies), move to another category, hide and restore a thread or reply; all audited
- [ ] Pin: `CATEGORY` keeps the thread on top of its category's `latest` list, `GLOBAL` on top of every list and of the all-categories list, global before category, then by `last_reply_at`; pinning applies to the `latest` sort only (derived)
- [ ] Lock: a locked thread answers `409 THREAD_LOCKED` to new replies from members (FRM-04 check, now reachable by the endpoint); reading, reactions, accepted answers and edits stay; Moderators may still reply (derived)
- [ ] (hand-over to CMS-08) the lock is an application method `lock(threadId, locked, actor)` that the endpoint and CMS-08's subscriber both call, so an unpublish locks and a republish unlocks with audit actor `system`; a Moderator can unlock a thread that unpublishing locked (derived)
- [ ] Move: `category_id` changes in one transaction; a move into the system category "Blog discussions", out of it for a Discussion thread (`post_id` set), or to the same category is refused (`409`); category counts follow because they are read by query (derived)
- [ ] Hide sets `status HIDDEN`, restore sets `VISIBLE`; hidden threads and replies are excluded from every public read: lists, the thread view and reply list for non-moderators (`404` / left out), category counts and `latest`, `reply_count`, tag counts, `ThreadDirectory`, search, sitemap, Open Graph and the member activity lists (derived)
- [ ] A caller with `FORUM_MODERATE` who calls the public thread view or reply list with a bearer token also gets the hidden thread or hidden replies, flagged `hidden: true`, so the thread page can offer "Restore"; no list shows hidden items (derived)
- [ ] Hiding a reply recomputes `reply_count` in the same transaction and, when it is the accepted answer, calls `clearAcceptedAnswer` (hand-over from FRM-07); restoring does not re-accept (derived)
- [ ] Only `VISIBLE` items can be hidden and only `HIDDEN` ones restored (a `PENDING_APPROVAL` post is FRM-12/FRM-14's); the answers are `409 ALREADY_HIDDEN` and `409 NOT_HIDDEN` (derived)
- [ ] Audit entries `thread.pinned`, `thread.unpinned`, `thread.locked`, `thread.unlocked`, `thread.moved`, `thread.hidden`, `thread.restored`, `reply.hidden`, `reply.restored`: target `thread`/`reply` and id, `before`/`after` of the field changed (`pinned`, `locked`, `categoryId`, `status`), the reason for a hide; one entry per action (derived)
- [ ] (hand-over to FRM-12) hide and restore are application methods `hide(target, reason, actor)` / `restore(target, actor)` that FRM-12's decisions call (derived)
- [ ] Tests: each endpoint's five cases; a Member and a staff token without `mfa` refused; hidden content absent from lists, counts and reads; lock refuses a reply; the audit rows (derived)

## 4. Data and events

No new column: `pinned`, `locked`, `status`, `category_id` are FRM-03's. Migration `V202612111900__forum_moderation_indexes.sql`:
partial index on `threads(category_id, last_reply_at DESC)` where `pinned <> 'NONE'` and on `threads(status)` where
`status <> 'VISIBLE'`. No new event; every audit entry travels as `forum.audit.recorded`. Package `forum.moderation`.

## 5. Security

`FORUM_MODERATE` (staff, `mfa: true`) on the application methods; the lock method is also called by the system with actor
`system`. Hiding is allowed on any thread, whoever wrote it. Reasons are plain text and shown to staff only; they are not copied into public responses. Every action is audited (ARCHITECTURE §7.3).

## 6. Frontend

`forum-write` chunk (the public chunk must not import admin code): `ModeratorMenu`, lazy-loaded on the thread page behind
`<Can perm="FORUM_MODERATE">`, with pin, lock, move (category select) and hide or restore of the thread, and a per-reply
hide or restore. Dialogs keep focus and close on Escape; a hidden thread or reply shows a "Hidden" banner to Moderators.
Lock and pin badges on thread rows. Tests: menu hidden for Members, move dialog, hidden banner.

## 7. Result
