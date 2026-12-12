# FRM-09 — Edit history

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Done |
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

- [x] Every edit after 5 minutes keeps a revision; "edited" marker; history visible to the author and Moderators
- [x] A revision stores the version that the edit replaced (title for a first post, `body_html`), the account that made the edit (`edited_by`, a Moderator for a moderator edit) and the time of the edit; `revision` counts 1, 2, … per post (derived)
- [x] The cut-off: an edit when `now - created_at ≤ 5 minutes` (inclusive, `Clock`) keeps no revision and sets no `edited_at`; a later edit keeps one revision and sets `edited_at`; this replaces FRM-04's rule that every edit sets `edited_at` (derived)
- [x] The revision is written in the same transaction as the edit, from the stored values before they change; an edit that changes nothing keeps no revision (derived)
- [x] History access: the author of the post or `FORUM_MODERATE`; any other member, and a guest, cannot read it (`404` for a member, `401` for a guest); a Moderator's edit of someone else's post shows in the author's history with the Moderator as `edited_by` (derived)
- [x] Deleting a reply (FRM-04) deletes its revisions in the same transaction, and its history answers `404`; a hidden post keeps its revisions (derived)
- [x] The "edited" marker is `editedAt` in thread and reply reads: shown for every edit past the 5 minutes, also to guests, without any history link for them (derived)
- [x] Bodies in a revision were sanitized when stored and are shown through `RichTextView`; the list is paginated and ordered newest first (derived)
- [x] Tests: 5-minute boundary with a fixed `Clock`, moderator edit, thread and reply histories, access cases, deleted reply, two concurrent edits keep two revisions with distinct numbers (derived)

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

Slice A (forum):

- Migration `V202612121500__forum_reply_revisions.sql` (`forum.reply_revisions`, DATABASE §6): the spec's columns with
  the S group, `title` `VARCHAR(120)` set exactly for a first post (`reply_revisions_title_chk`), `revision ≥ 1`, the two
  partial unique indexes, index (`thread_id`), foreign keys to `threads` and `replies`; `created_at` is the time of the
  edit and `created_by` repeats `edited_by`.
- Package `forum.history`: `domain.EditHistoryRule` (the five-minute rule, inclusive), `domain.Revision`,
  `application.EditHistory` (`keepFirstPost`, `keepReply`, `forgetReply`, `Propagation.MANDATORY`: they run in the
  caller's transaction), `application.ReadEditHistory` (`listThreadRevisions`, `listReplyRevisions`), `RevisionStore` /
  `infrastructure.JdbcRevisionStore` (the next number is `max + 1` in the insert, after the post's conditional update, so
  under its row lock), `api.EditHistoryController`. Responses `ForumRevisionPage` / `ForumRevisionView`
  (`editedBy` reuses the `ThreadAuthor` schema, null for a deleted account; one `MemberDirectory.find` per page).
- `Thread.edit` and `Reply.edit` now answer whether a revision must be kept: an edit that changes nothing moves nothing;
  one within five minutes of `created_at` changes the content but sets no `edited_at`; a later one sets `edited_at`.
  `ManageThreads.editThread` and `ManageReplies.editReply` keep the values read before the edit (version-checked, so
  they are the stored ones) after the successful update; `ManageReplies.deleteOwnReply` deletes the reply's revisions.
- No new error code, no event, no audit entry; `errorMessages.ts`, ARCHITECTURE §6.4 and GLOSSARY ("Edit history"
  is already there) unchanged.

Checks (slice A): `./mvnw clean verify -Dmodule=forum` (172 unit, 69 integration tests, JaCoCo green), `spotless:check`,
`sh scripts/gen-api.sh` (`api.ts` regenerated); frontend `typecheck` and `format:check` green with the new types.
Tests: `EditHistoryRuleTest` (the boundary with a fixed instant, an unchanged edit), `EditHistoryTest` (both histories,
moderator edit, access, paging and the one directory call, deleted and hidden replies, a system thread),
`EditHistoryIT` (both endpoints: success, `400`, `404` for another member and unknown posts, `401` for a guest, a stale
version keeps no revision as the conflict case, the marker in the public reads, deletion, two concurrent edits numbered
1 and 2). FRM-03's and FRM-04's in-window edit tests now expect no marker (edits made right after posting).

Decisions and deviations:

- History lookups read the thread in any status except deleted (`ThreadStore.findByNumber`), so a hidden thread or reply
  keeps a readable history for its author and Moderators; a system thread's history is for Moderators only.
- An edit that changes nothing (same title, body and text after sanitizing) keeps no revision and sets no marker, but
  still raises the version, as before.
- The response records are named `ForumRevisionPage` / `ForumRevisionView`: `RevisionPage` and `RevisionView` are
  CMS-03's schema names, and springdoc names schemas by the simple class name.
- The domain class is `EditHistoryRule`, not "grace": GLOSSARY keeps "Grace period" for Identity.
- Reading the history needs only a signed-in caller (no `FORUM_PARTICIPATE`): an author whose email became unverified
  still reads their own history; the data-level check is the only gate.

Slice C (frontend):

- `components/EditedMarker.tsx` (public chunk): " · edited <time>" beside the post date of the first post (`ThreadPage`)
  and of each reply (`ReplyList`), shown whenever the read carries `editedAt`, also to guests. For the post's author and
  holders of `FORUM_MODERATE` (`threadRules.canReadHistory`; a system thread's for Moderators only) it is a link-styled
  button that opens the history; anyone else sees plain text. Closing the dialog puts the focus back on the marker.
- `components/HistoryDialog.tsx` (lazy group `forum-write`, `ForumWriteGroup page="history"`): an antd `Modal` (focus
  trapped) titled "Edit history of the first post" / "… of reply #n", the earlier versions newest first, 20 a page with
  `Pagination` when there are more; each shows "Version n · replaced <time> by <editor>" (`AuthorName`, "Deleted member"
  for a deleted account), the earlier title for a first post, and the body through `RichTextView`; a refusal shows the
  API error.
- `api.ts`: `usePostRevisions(number, replyNumber | null, page)` (`listThreadRevisions` / `listReplyRevisions`), keys
  `forumKeys.revisions` / `revisionPage` under the thread's key; `useEditThread` and `useEditReply` also invalidate the
  thread's histories. `types.ts`: `ForumRevisionView`, `ForumRevisionPage` (aliases of the generated types),
  `REVISIONS_PAGE_SIZE`.
- DATABASE §6 `threads` and `replies` rows: `edited_at` is set by an edit more than 5 minutes after `created_at`.

Checks (slice C): `pnpm install --frozen-lockfile`, `format:check`, `lint`, `typecheck`, `test` (76 files, 450 tests),
`build` with the bundle check green (the dialog lands in the `forumWrite` chunk, the marker in `public`). Tests:
`pages/ThreadHistory.test.tsx` (the marker without a link for a guest after a late edit, no marker after an early one, no
link for another member, the author's dialog lists the first post's versions newest first with editor and title and gives
the focus back on close, a Moderator reads another member's reply history, the API error shown).

Decisions and deviations (slice C):

- The marker owns its dialog state and mounts `ForumWriteGroup` itself, so `ThreadPage` and `ReplyList` change by one
  line each (other forum features change them in parallel).
- The marker reads "edited <time>" in the browser's locale, like the post date beside it.
- The marker's visibility of the history link follows the backend's data-level check (author or `FORUM_MODERATE`); it
  does not ask for `FORUM_PARTICIPATE`, as the backend does not.

Integration notes (onto the forum group branch with FRM-10, FRM-05, CMS-09 and the other newer work):

- `ManageThreads.editThread` and `ManageReplies.editReply` keep FRM-05's mention recording on every edit and FRM-09's
  revision after it; the constructors take FRM-10's `Subscriptions` (and `RecipientPicker` for replies) and FRM-05's
  `Mentions` beside `EditHistory`. `EditHistoryTest` builds both services with the new dependencies.
- The history stays out of every public read: CMS-09's `ThreadSearch`, OPS-12's Open Graph pages and CMS-11's sitemap
  read only the current post, never `forum.reply_revisions`; thread and reply reads carry `editedAt` as before.
- Checks after the pick: `-Dmodule=forum` (324 unit, 185 integration tests), `spotless:check`, `gen-api.sh` (no change);
  frontend `format:check`, `lint`, `typecheck`, `test` (711), `build` with the bundle check green.

Follow-ups: revisions are not in the member's data export (the spec does not ask for it).
