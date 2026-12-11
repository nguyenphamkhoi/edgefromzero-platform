# FRM-09 — Edit history

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Planned |
| Depends on | FRM-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-09 |

Slices: A forum · C frontend

## 1. Goal

An edit of a Thread's first post or of a Reply made more than five minutes after it was posted keeps the earlier version;
the post shows "edited", and its author and Moderators can read the history.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/forum/threads/{number}/revisions` | the thread's author or `FORUM_MODERATE` | `page`, `size` (≤ 50, default 20) | `200 {items: [{revision, title, bodyHtml, editedBy, editedAt}], page, size, total}` newest first | `401`, `404 THREAD_NOT_FOUND` (also for anyone else) |
| GET | `/api/v1/forum/threads/{number}/replies/{replyNumber}/revisions` | the reply's author or `FORUM_MODERATE` | the same | the same (`title` null) | `401`, `404 REPLY_NOT_FOUND` (also for anyone else, and for a deleted reply) |

Thread and reply reads (FRM-03, FRM-04) carry `editedAt`; the history is not public. `editedBy` comes from one
`MemberDirectory.find` call. Method names: `listThreadRevisions`, `listReplyRevisions`.

## 3. Rules and acceptance criteria

- [ ] Every edit after 5 minutes keeps a revision; "edited" marker; history visible to the author and Moderators
- [ ] A revision stores the version that the edit replaced (title for a first post, `body_html`), the account that made the edit (`edited_by`, a Moderator for a moderator edit) and the time of the edit; `revision` counts 1, 2, … per post (derived)
- [ ] The cut-off: an edit when `now - created_at ≤ 5 minutes` (inclusive, `Clock`) keeps no revision and sets no `edited_at`; a later edit keeps one revision and sets `edited_at`; this replaces FRM-04's rule that every edit sets `edited_at` (derived)
- [ ] The revision is written in the same transaction as the edit, from the stored values before they change; an edit that changes nothing keeps no revision (derived)
- [ ] History access: the author of the post or `FORUM_MODERATE`; any other member, and a guest, cannot read it (`404` for a member, `401` for a guest); a Moderator's edit of someone else's post shows in the author's history with the Moderator as `edited_by` (derived)
- [ ] Deleting a reply (FRM-04) deletes its revisions in the same transaction, and its history answers `404`; a hidden post keeps its revisions (derived)
- [ ] The "edited" marker is `editedAt` in thread and reply reads: shown for every edit past the 5 minutes, also to guests, without any history link for them (derived)
- [ ] Bodies in a revision were sanitized when stored and are shown through `RichTextView`; the list is paginated and ordered newest first (derived)
- [ ] Tests: 5-minute boundary with a fixed `Clock`, moderator edit, thread and reply histories, access cases, deleted reply, two concurrent edits keep two revisions with distinct numbers (derived)

## 4. Data and events

DATABASE §6 `reply_revisions` (S): the row says "`reply_id` (or `thread_id` for the first post)"; this feature creates it as
`thread_id` (not null, fk `threads`), `reply_id` (nullable, fk `replies`; null = the first post), `revision`, `title`
(nullable), `body_html`, `edited_by` (account id, no fk), two partial unique indexes, `reply_revisions_first_uq` (`thread_id`, `revision`) where `reply_id IS NULL` and
`reply_revisions_reply_uq` (`reply_id`, `revision`) where `reply_id IS NOT NULL`, index (`thread_id`) (DATABASE §6 row to be amended). Migration
`V202612121500__forum_reply_revisions.sql`. No event, no audit entry beyond FRM-03/FRM-04's moderator-edit audits. Package
`forum.history`.

## 5. Security

Data-level check in the application method (author id or `FORUM_MODERATE`, otherwise `404`). History is never in a public
endpoint or an Open Graph page. Revisions stay when the editing account is deleted (the posts stay, plan decision 33).

## 6. Frontend

Public chunk: the "edited <time>" marker beside the post date. `forum-write` chunk: `HistoryDialog` opened from the marker
by the author or a Moderator: a list of earlier versions with editor and time, each rendered with `RichTextView`, focus
trapped and restored on close. Tests: marker shown after a late edit and absent after an early one, the dialog lists versions,
no link for other members.

## 7. Result
