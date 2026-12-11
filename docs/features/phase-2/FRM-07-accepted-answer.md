# FRM-07 — Accepted answer

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ notification, frontend) |
| Status | Planned |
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

- [ ] In a Q&A category the thread author or a Moderator marks one reply as the accepted answer (changeable); shown under the first post; thread shows "solved"; `forum.answer.accepted`
- [ ] Accepting needs the thread's `category.qa_mode`; otherwise `409 NOT_A_QA_CATEGORY`; the reply must be one of this thread's visible, not deleted replies (never the first post), else `404 REPLY_NOT_FOUND` (derived)
- [ ] Only one accepted reply per thread: accepting another one replaces the first in the same transaction; `solved` is `accepted_reply_id IS NOT NULL`; the lists and the thread view read it, nothing else stores it (derived)
- [ ] A locked thread still takes an accepted answer (a lock stops new replies only); a muted member gets `403 MEMBER_MUTED`; a member who is neither the thread's author nor a Moderator gets `403`; a system thread (no author) is accepted by Moderators only (derived)
- [ ] `forum.answer.accepted` v1 `{threadId, replyId, replyAuthorId, acceptedBy}` is published in the same transaction when the accepted reply changes; no event when the thread's author accepts their own reply, none when the same reply is accepted again, one for each change to a new reply (derived)
- [ ] A Moderator who accepts or clears an answer on another member's thread writes audit `thread.answer-changed` (`before`/`after` `{replyNumber}`) (derived)
- [ ] Turning `qa_mode` off later keeps the accepted answer shown but disables new marking (derived)
- [ ] Deleting the accepted reply (FRM-04) clears `accepted_reply_id` in the same transaction; (hand-over to FRM-08) the thread aggregate offers `clearAcceptedAnswer(replyId)`, which FRM-08's hide of that reply calls (derived)
- [ ] (hand-over from NTF-01) the notification subscriber `notification.answer-accepted` calls `Notifications.notify(recipients = replyAuthorId, ANSWER_ACCEPTED, title, link, sourceEventId)`; the link is `/forum/t/<n>/<slug>#reply-<k>` built through `ThreadDirectory.byId` and the reply's number (ARCHITECTURE §6.4 payload needs `replyNumber`: add it); the same event twice gives one notification; default channel in-app (plan decision 10)
- [ ] Concurrent accepts by the author and a Moderator end with one accepted reply and no `500` (`@Version`); multi-thread test (derived)
- [ ] Tests: the five endpoint cases; non-Q&A category; first post as target; own reply (no event); change of answer; subscriber twice (derived)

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
