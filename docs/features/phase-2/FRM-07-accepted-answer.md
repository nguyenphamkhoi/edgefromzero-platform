# FRM-07 — Accepted answer

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ notification, frontend) |
| Status | Done |
| Depends on | FRM-04, NTF-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-07 |

Slices: A forum · B notification · C frontend

## 1. Goal

In a Q&A Category the Thread's author, or a Moderator, marks one Reply as the Accepted answer and can change it; the Thread
then shows "solved" and the answer under its first post, and the Reply's author is told.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| PUT | `/api/v1/forum/threads/{number}/accepted-answer` | `FORUM_PARTICIPATE` (the thread's author) or `FORUM_MODERATE` | `{replyNumber}` | `200 {thread}` | `400 VALIDATION_FAILED`, `403 FORBIDDEN` (not the author, not a Moderator), `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`, `404 REPLY_NOT_FOUND`, `409 NOT_A_QA_CATEGORY` |
| DELETE | `/api/v1/forum/threads/{number}/accepted-answer` | the same | — | `204` (also when none is set) | `403`, `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`, `409 NOT_A_QA_CATEGORY` |

The thread view (FRM-03) gains `acceptedAnswer: {number, author, bodyHtml, createdAt}` or null; list items already carry
`solved`. Method names: `acceptAnswer`, `clearAcceptedAnswer`.

## 3. Rules and acceptance criteria

- [x] In a Q&A category the thread author or a Moderator marks one reply as the accepted answer (changeable); shown under the first post; thread shows "solved"; `forum.answer.accepted`
- [x] Accepting needs the thread's `category.qa_mode`; otherwise `409 NOT_A_QA_CATEGORY`; the reply must be one of this thread's visible, not deleted replies (never the first post), else `404 REPLY_NOT_FOUND` (derived)
- [x] Only one accepted reply per thread: accepting another one replaces the first in the same transaction; `solved` is `accepted_reply_id IS NOT NULL`; the lists and the thread view read it, nothing else stores it (derived)
- [x] A locked thread still takes an accepted answer (a lock stops new replies only); a muted member gets `403 MEMBER_MUTED`; a member who is neither the thread's author nor a Moderator gets `403`; a system thread (no author) is accepted by Moderators only (derived)
- [x] `forum.answer.accepted` v1 `{threadId, replyId, replyAuthorId, acceptedBy}` is published in the same transaction when the accepted reply changes; no event when the thread's author accepts their own reply, none when the same reply is accepted again, one for each change to a new reply (derived)
- [x] A Moderator who accepts or clears an answer on another member's thread writes audit `thread.answer-changed` (`before`/`after` `{replyNumber}`) (derived)
- [x] Turning `qa_mode` off later keeps the accepted answer shown but disables new marking (derived)
- [x] Deleting the accepted reply (FRM-04) clears `accepted_reply_id` in the same transaction; (hand-over to FRM-08) the thread aggregate offers `clearAcceptedAnswer(replyId)`, which FRM-08's hide of that reply calls (derived)
- [x] (hand-over from NTF-01) the notification subscriber `notification.answer-accepted` calls `Notifications.notify(recipients = replyAuthorId, ANSWER_ACCEPTED, title, link, sourceEventId)`; the link is `/forum/t/<n>/<slug>#reply-<k>` built through `ThreadDirectory.byId` and the reply's number (ARCHITECTURE §6.4 payload needs `replyNumber`: add it); the same event twice gives one notification; default channel in-app (plan decision 10)
- [x] Concurrent accepts by the author and a Moderator end with one accepted reply and no `500` (`@Version`); multi-thread test (derived)
- [x] Tests: the five endpoint cases; non-Q&A category; first post as target; own reply (no event); change of answer; subscriber twice (derived)

## 4. Data and events

No new column: `forum.threads.accepted_reply_id` exists from FRM-03. Migration
`V202612111800__forum_threads_accepted_reply_fk.sql` adds the foreign key `threads_accepted_reply_fk` to `forum.replies(id)`
(`ON DELETE SET NULL`) and its index. Published: `forum.answer.accepted` v1. Subscribed by notification
(`notification.answer-accepted`). Package `forum.thread` (aggregate method `acceptAnswer`) plus the subscriber in the
notification module (next to NTF-01's `notify` API).

## 5. Security

Data-level check in the application method: the caller is the thread's `author_id` or holds `FORUM_MODERATE`. The mute
check applies. Audit for Moderator actions on others' threads. The event holds ids; the notification text is built by
notification from facades, never from the event.

## 6. Frontend

Public chunk: an "Accept answer" / "Unaccept" button on each reply for the thread's author and Moderators in a Q&A category
(`<Can>` for staff plus an ownership check); `AcceptedAnswer` block under the first post with a link to the reply, the
accepted reply marked in the list; a "Solved" badge on the thread header and the list rows. The button mutation invalidates
the thread and list keys. Tests: button visibility by role and category, badge, block.

## 7. Result

Slice A (forum):

- Migration `V202612111800__forum_threads_accepted_reply_fk.sql`: foreign key `threads_accepted_reply_fk`
  (`ON DELETE SET NULL`) and the partial index `threads_accepted_reply_idx` (DATABASE §6).
- Package `forum.thread`: aggregate methods `Thread.acceptAnswer(replyId)` (true when the answer changed) and
  `Thread.clearAcceptedAnswer()` (next to FRM-03's `clearAcceptedAnswer(replyId)`); `AcceptAnswers` (`acceptAnswer`,
  `clearAcceptedAnswer`), the port `AcceptedAnswerStore` with `JdbcAcceptedAnswerStore` (reads `forum.replies`),
  `AcceptedAnswerViews` (the thread view with its answer, one `MemberDirectory` call for both authors),
  `AcceptedAnswerController` (`PUT`/`DELETE /api/v1/forum/threads/{number}/accepted-answer`), `AnswerEvents`
  (`forum.answer.accepted` v1 with `replyNumber`), error code `NOT_A_QA_CATEGORY` (409, `AcceptedAnswerErrorCode`).
- The thread view (`GET` public, the edit's and the accept's response) gains `acceptedAnswer {number, author, bodyHtml,
  createdAt}` or null; `ReadThreads` and `ManageThreads` build it through `AcceptedAnswerViews`. List items keep `solved`.
- Deleting the accepted reply (FRM-04's `deleteOwnReply` with FRM-03's `clearAcceptedAnswer(replyId)`) clears it in the
  same transaction; covered through the endpoints. FRM-08's hide calls the same method.

Slice B (notification): `notification.inapp.infrastructure.AnswerAcceptedSubscriber` (`notification.answer-accepted`)
reads the event, takes the title and the link `/forum/t/<n>/<slug>#reply-<k>` from `ThreadDirectory.byId` and calls
`Notifications.notify({replyAuthorId}, ANSWER_ACCEPTED, "Your answer was accepted: <title>", link, eventId)`; the
default channel is in-app (NTF-04's `PreferenceType`). The same event twice writes one row.

Checks (backend): `./mvnw clean verify -Dmodule=forum` (172 unit, 74 integration tests) and `-Dmodule=notification`
(179 unit, 102 integration tests) green, `spotless:check` green,
`sh scripts/gen-api.sh` run (`api.ts` regenerated; `errorMessages.ts` has `NOT_A_QA_CATEGORY`, `typecheck` green). Tests: `ThreadTest` (accept and clear), `AcceptAnswersTest` (14 cases), `ReadThreadsTest`
(the answer in the view, one directory call), `AcceptedAnswersIT` (the five cases of both endpoints, non-Q&A category,
first post as target, own reply without event, change of answer, the audit, the lock, `qa_mode` turned off later, deletion
of the accepted reply, the foreign key, the event delivered twice to the subscriber, concurrent accepts by the author and a
Moderator), `AnswerAcceptedSubscriberTest` and `AnswerAcceptedSubscriberIT` (once per event, hidden thread).

Slice C (frontend, public chunk): `useAcceptAnswer` (`PUT`, puts the returned thread into its key) and
`useClearAcceptedAnswer` (`DELETE`, refetches the thread) in `features/forum/api.ts`, both invalidating the thread list
keys; the rule `canAcceptAnswer` (`threadRules.ts`); `AcceptAnswerButton` ("Accept answer" / "Unaccept", the refusal's
message next to it) on each shown reply of `ReplyList`, which also marks the accepted reply with an "Accepted answer" tag;
the `AcceptedAnswer` block under the first post of `ThreadPage` (author, date, body through `RichTextView`, a link to
`#reply-<n>`). The "Solved" badge of the thread header and the Category list rows existed from FRM-03 and is now tested.

Checks (frontend): `pnpm install --frozen-lockfile`, `format:check`, `lint`, `typecheck`, `test` (451, of them 7 in
`AcceptedAnswer.test.tsx`: author's button and the accept, block with link and marked reply, a Moderator's unaccept, no
button for another member, a guest or outside Q&A mode with the answer still shown, the refusal message, the list badge),
`build` with the bundle check green.

Decisions and deviations (frontend):

- The button's visibility is the rule `canAcceptAnswer(user, thread, reply)` (as FRM-03's `canEditThread`), not a
  `<Can>` wrapper: it combines `FORUM_MODERATE`, `FORUM_PARTICIPATE` with the ownership check and the category's
  `qaMode`, which a single `<Can perm>` cannot express. A system thread (no author) shows the button to Moderators only.
- The button shows also in a locked thread (a lock stops new replies only) and never on a deleted reply; a Mute is left to
  the backend's `403 MEMBER_MUTED`, shown next to the button.
- "Unaccept" sits on the accepted reply only; the block under the first post has no button.

Decisions and deviations (backend):

- Concurrent accepts are serialised by the thread's row lock (`ThreadStore.lockVisibleByNumber`, as FRM-04's replies),
  not by the thread's `@Version`: `accepted_reply_id` is written through `ThreadStore.updateReplies`, which keeps the
  version, so an accept does not invalidate an open edit of the first post. Both concurrent requests answer `200`; the
  later one wins, and one reply stays accepted.
- "No event when the thread's author accepts their own reply" is applied as "no event when the member who accepts wrote the
  reply" (a Moderator accepting their own reply in another's thread is not told either).
- Order of the checks: Mute (`403 MEMBER_MUTED`), thread (`404 THREAD_NOT_FOUND`, also for a hidden thread), rights
  (`403 FORBIDDEN`, decision 51), Q&A mode (`409`), reply (`404 REPLY_NOT_FOUND`). The access check is
  `hasAnyAuthority('FORUM_PARTICIPATE', 'FORUM_MODERATE')`, so a Moderator without the Member role may act too.
- `replyNumber` is required and `≥ 0` (`400 VALIDATION_FAILED` when missing or negative); `0`, the first post's position,
  and any number without a shown reply of this thread answer `404 REPLY_NOT_FOUND`. A non-numeric thread number in the
  path answers the app's usual `400 MALFORMED_REQUEST`.
- Accepting the same reply again and clearing when none is set change nothing: no write, no event, no audit entry.
- The audit action `thread.answer-changed` is described in the `forum.answer.accepted` row of ARCHITECTURE §6.4 rather
  than appended to the shared `<module>.audit.recorded` row, to keep parallel features' merges apart; `before`/`after` are
  `{replyNumber}` or null for none.
- The new controller `AcceptedAnswerController` keeps `ThreadController` untouched; it repeats its six-line actor helper.
- The notification of a thread that is no longer visible is skipped (the subscriber names nobody).
