# FRM-08 — Pin, lock, move, hide

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Done |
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

- [x] Moderators pin (per category and globally), lock (no new replies), move to another category, hide and restore a thread or reply; all audited
- [x] Pin: `CATEGORY` keeps the thread on top of its category's `latest` list, `GLOBAL` on top of every list and of the all-categories list, global before category, then by `last_reply_at`; pinning applies to the `latest` sort only (derived)
- [x] Lock: a locked thread answers `409 THREAD_LOCKED` to new replies from members (FRM-04 check, now reachable by the endpoint); reading, reactions, accepted answers and edits stay; Moderators may still reply (derived)
- [x] (hand-over to CMS-08) the lock is an application method `lock(threadId, locked, actor)` that the endpoint and CMS-08's subscriber both call, so an unpublish locks and a republish unlocks with audit actor `system`; a Moderator can unlock a thread that unpublishing locked (derived)
- [x] Move: `category_id` changes in one transaction; a move into the system category "Blog discussions", out of it for a Discussion thread (`post_id` set), or to the same category is refused (`409`); category counts follow because they are read by query (derived)
- [x] Hide sets `status HIDDEN`, restore sets `VISIBLE`; hidden threads and replies are excluded from every public read: lists, the thread view and reply list for non-moderators (`404` / left out), category counts and `latest`, `reply_count`, tag counts, `ThreadDirectory`, search, sitemap, Open Graph and the member activity lists (derived)
- [x] A caller with `FORUM_MODERATE` who calls the public thread view or reply list with a bearer token also gets the hidden thread or hidden replies, flagged `hidden: true`, so the thread page can offer "Restore"; no list shows hidden items (derived)
- [x] Hiding a reply recomputes `reply_count` in the same transaction and, when it is the accepted answer, calls `clearAcceptedAnswer` (hand-over from FRM-07); restoring does not re-accept (derived)
- [x] Only `VISIBLE` items can be hidden and only `HIDDEN` ones restored (a `PENDING_APPROVAL` post is FRM-12/FRM-14's); the answers are `409 ALREADY_HIDDEN` and `409 NOT_HIDDEN` (derived)
- [x] Audit entries `thread.pinned`, `thread.unpinned`, `thread.locked`, `thread.unlocked`, `thread.moved`, `thread.hidden`, `thread.restored`, `reply.hidden`, `reply.restored`: target `thread`/`reply` and id, `before`/`after` of the field changed (`pinned`, `locked`, `categoryId`, `status`), the reason for a hide; one entry per action (derived)
- [x] (hand-over to FRM-12) hide and restore are application methods `hide(target, reason, actor)` / `restore(target, actor)` that FRM-12's decisions call (derived)
- [x] Tests: each endpoint's five cases; a Member and a staff token without `mfa` refused; hidden content absent from lists, counts and reads; lock refuses a reply; the audit rows (derived)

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

Slice A (forum):

- Migration `V202612111900__forum_moderation_indexes.sql`: `threads_pinned_idx` (`category_id`, `last_reply_at DESC`)
  where `pinned <> 'NONE'` and `threads_not_visible_idx` (`status`) where `status <> 'VISIBLE'` (DATABASE §6). No column,
  no event.
- Aggregate methods: `Thread.pin`, `lock`, `moveTo`, `hide`, `restore` (each answers whether it changed anything; the
  Category id is no longer final), `Thread.discussion()`; `Reply.hide`, `Reply.restore` (status no longer final). Stores:
  `ThreadStore.lockById` and `updateModeration` (status, pin, lock, Category; neither the `version` nor the "edited"
  marker moves), `ReplyStore.findById`, `updateStatus`, `listWithHidden`, `countWithHidden`.
- Package `forum.moderation`: `ForumModeration` holds the operations other features call without a permission check:
  `lock(threadId, locked, actor)` (hand-over to CMS-08), `hide(target, reason, actor)` / `restore(target, actor)` with
  `ModerationTarget` (`THREAD`/`REPLY` + id) and the per-target `hideThread`, `restoreThread`, `hideReply`,
  `restoreReply` (hand-over to FRM-12); `ModerationActor.system()` is audited as `system`. `ModerateThreads` holds the
  seven `FORUM_MODERATE` methods of §2 by thread number; `ModerationController` the endpoints; `ModerationAudit` writes
  one `forum.audit.recorded` per change. Error codes `ALREADY_HIDDEN`, `NOT_HIDDEN`, `SAME_CATEGORY`,
  `SYSTEM_CATEGORY_PROTECTED` (409).
- Hiding a Reply locks the Thread row, recounts `reply_count` and calls `Thread.clearAcceptedAnswer` (hand-over from
  FRM-03, d46); restoring recounts and does not re-accept. `last_reply_at` stays.
- Pinned ordering in `JdbcThreadStore.listVisible` for `latest` only: one Category's list `GLOBAL`, then `CATEGORY`, then
  the rest; the all-categories list `GLOBAL` first; each group by `last_reply_at DESC`.
- Reads: `ThreadView.hidden` and `ReplyView.hidden`. `GET /api/v1/public/forum/threads/{number}` and its `/replies` take
  the optional bearer token: a holder of `FORUM_MODERATE` (only in an `mfa` token, by the role map) also gets a hidden
  thread and hidden replies, flagged; lists, category counts, `ThreadDirectory` and the view ping keep hidden threads out
  (they already filtered on `VISIBLE`).

Checks (slice A): `./mvnw clean verify -Dmodule=forum` (183 unit, 76 integration tests) green, `spotless:check` green,
`sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (444), `build` with the bundle check green
(the forum `testData.ts` factories gained `hidden: false`, and `errorMessages.ts` four lines).

Decisions and deviations (slice A):

- A pin or lock to the value the thread already has answers `200` and writes and audits nothing (as FRM-01's empty edit);
  `CATEGORY` → `GLOBAL` is a `thread.pinned` with that `before`/`after`.
- `GLOBAL` leads the all-categories list and the list of its own Category; it is not injected into other Categories'
  lists (the counts and the category filter stay exact).
- A Discussion thread (`post_id` set) is never moved (`409 SYSTEM_CATEGORY_PROTECTED`), which covers "out of the system
  category"; the checks run in the order thread `404`, category `404`, `SAME_CATEGORY`, into a system category,
  Discussion thread.
- The spec's `SYSTEM_CATEGORY_PROTECTED` is a new code next to FRM-01's `CATEGORY_SYSTEM_PROTECTED`, so the move gets its
  own message.
- An unknown `scope` or a malformed `categoryId` is `400 MALFORMED_REQUEST` (the platform's answer to an unreadable body);
  a missing field `400 VALIDATION_FAILED`. The hide body is optional; `reason` is trimmed and must then be 3–300
  characters.
- A hide of a `PENDING_APPROVAL` thread or reply answers `409 ALREADY_HIDDEN` and a restore `409 NOT_HIDDEN` (only
  `VISIBLE` and `HIDDEN` move here); a deleted reply is `404 REPLY_NOT_FOUND`. Moderation acts on a thread of any status;
  the Moderator's public read leaves a pending thread out.
- The audit `before`/`after` hold the changed field only (no number or title); `updated_by` is the account id or
  `system`.

Slice C (frontend):

- `features/forum/moderation/` (`api.ts` with `useSetThreadPin`, `useSetThreadLock`, `useMoveThread`,
  `useHideThread`, `useRestoreThread`, `useHideReply`, `useRestoreReply`; `types.ts`; `schemas.ts` with `moveSchema` and
  `hideSchema`): a thread call puts the answer into the thread's query and invalidates the Category counts and lists; a
  reply call invalidates the thread (count, accepted answer, replies) and the lists.
- Components, loaded only through the lazy group `forum-write` (`ForumWriteGroup` pages `moderate` and
  `moderate-reply`): `ModeratorMenu` (a toolbar "Moderation": the two pin scopes the thread does not have and Unpin,
  Lock/Unlock, Move…, Hide… or Restore, one error alert), `MoveThreadDialog` (a Category select without the current
  and the system Categories), `HideDialog` (optional reason, 3–300 characters once trimmed, shared by thread and
  reply), `ReplyModeration` (Hide… or Restore per reply, none on a deleted reply). The antd `Modal`s keep focus and close
  on Escape.
- `ThreadPage`: the toolbar under the header behind `<Can perm="FORUM_MODERATE">`, a "Hidden" warning banner on a hidden
  thread, and the reply moderation passed to `ReplyList` (new optional `moderation` prop) only for holders of
  `FORUM_MODERATE`; `ReplyList` shows the "Hidden" banner on a hidden reply. The lock and pin badges on thread rows and
  the thread header were already there (FRM-03).
- Tests: `moderation/schemas.test.ts`, `moderation/components/ModeratorMenu.test.tsx` (pin, lock, restore, the error
  alert, the move dialog with its validation and the targets it leaves out, the hide dialog with its validation and the
  trimmed reason, Escape), `pages/ThreadModeration.test.tsx` (no tools for a Member or a guest, the toolbar and per-reply
  Hide for a Moderator, the hidden thread and hidden reply banners, reply restore and hide).

Checks (slice C): frontend `format:check`, `lint`, `typecheck`, `test` (458), `build` with the bundle check green; the
admin moderation URLs land only in the `forumWrite` chunk. No backend change, no Maven run.

Frontend decisions and deviations:

- The moderation hooks live in their own folder `features/forum/moderation/api.ts` (not in `features/forum/api.ts`), so
  the public chunk never carries the admin calls and the shared forum files of the parallel features stay untouched.
- The "menu" is a row of buttons (`role="toolbar"`) rather than a dropdown: every action is one press and reachable by
  keyboard; only move and hide open a dialog. "Pin everywhere" is the label of `GLOBAL`.
- The page's moderation tests are a new file `ThreadModeration.test.tsx` beside `ThreadPage.test.tsx`.
