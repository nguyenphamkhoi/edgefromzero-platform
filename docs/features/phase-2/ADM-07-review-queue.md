# ADM-07 — Review queue

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Done |
| Depends on | CMS-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, ADM-07 |

Slices: A content · C frontend

## 1. Goal

An Administrator sees every Post in review with what changed since its last published Revision, and approves, schedules or
sends it back from one place.

## 2. API

`mfa: true`; the actions are CMS-02's endpoints, unchanged. Controller methods `listReviewQueue`, `viewReviewItem`.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/review-queue` | `POST_PUBLISH` | `page`, `size` (≤ 100, default 25) | `200 {items: [{id, title, kind, excerpt, author, submittedAt, revisionNumber, republication}], page, size, total}`, oldest submission first | `400 VALIDATION_FAILED`, `403` |
| GET | `/api/v1/admin/review-queue/{postId}` | `POST_PUBLISH` | — | `200 {post: {id, title, excerpt, kind, errorText, topics, bodyHtml, coverKey, coverAlt, youtubeId, repoRef, author, revisionNumber, submittedAt, version}, base: {revisionNumber, title, excerpt, bodyHtml, createdAt} \| null}` | `403`, `404` (not in review) |
| POST | `/api/v1/posts/{id}/approve`, `/send-back` | `POST_PUBLISH` | as CMS-02 | as CMS-02 | as CMS-02 |

`republication` is true when the post was published before (`first_published_at` set); `base` is null for a post that never was.

## 3. Rules and acceptance criteria

- [x] Posts `IN_REVIEW` with the diff to the last published revision, approve/schedule/send back (the CMS-02 actions in one place)
- [x] (hand-over from CMS-03) `base` is `PostRevisions.lastPublished(postId)`; `post.revisionNumber` and `submittedAt` are the newest `SUBMIT` revision; test: a once-published post, edited live, unpublished, edited and resubmitted shows the live-edit revision as base, not the draft's earlier revisions
- [x] The list holds only `IN_REVIEW` posts, oldest submission first, with authors from one batched `MemberDirectory.find` and revisions in one query per page (no N+1); a post leaves it as soon as it is approved, scheduled or sent back (derived)
- [x] The detail of a post in any other state is `404`; no endpoint of its own changes a post (derived)
- [x] Word diff written in the project, no library (decision 28): `wordDiff(old, new)` in `shared/diff/` splits plain text (from the HTML) into words and marks inserted and deleted runs; shown for title, excerpt and body; inline when both texts together are at most 20 000 words, above that side by side without marks and a notice; with no `base` the whole post is shown as new (derived)
- [x] Unit tests of `wordDiff`: identical, insertion, deletion, replacement, whitespace only, empty base, over the cap; component test that the three actions call CMS-02's endpoints and the queue refreshes (derived)
- [x] Both an approve at a time and a send back keep CMS-02's rules (comment required, future time only); a `409 POST_TRANSITION_INVALID` because another Administrator acted first shows a message and reloads the queue (derived)
- [x] Tests: queue contents and order, another state → `404`, forbidden (Author, Moderator; Administrator without `mfa`), paging bound, base for a never-published and a republished post (derived)

## 4. Data and events

No migration (prefix `V2026121120` unused): reads `content.posts` and `content.post_revisions`. No event, no new audit
action: approve, schedule and send back are audited by CMS-02. The author is read through `identity.facade.MemberDirectory`.

## 5. Security

`POST_PUBLISH` (Administrator) with `mfa: true`; Authors and Moderators get `403` (an Author sees only their own post's
status in the editor). Bodies are sanitized HTML shown through `RichTextView`; the diff view renders text nodes, never HTML
built from the diff.

## 6. Frontend

`admin` chunk, menu "Review" behind `<Can perm="POST_PUBLISH">`: `/admin/review` (`ReviewQueuePage`: paged table with title,
author, kind, submitted time, a "republication" tag) and `/admin/review/:postId` (`ReviewItemPage`: `WordDiffView` for title,
excerpt and body, the rendered post beside it, the `PostWorkflowActions` of CMS-02 limited to Approve now, Approve at…, Send
back). `features/admin/review/{api.ts,types.ts}`, `shared/diff/wordDiff.ts`. After an action the page returns to the queue
and invalidates the queue and the post queries.

## 7. Result

Slices A (content) and C (frontend) done.

- A content, no migration (prefix `V2026121120` unused), new feature package `content.review`: `ReviewQueueStore`
  (`JdbcReviewQueueStore`: one page query over `content.posts` with the newest `SUBMIT` Revision joined laterally,
  oldest submission first, then `id`; `count`; `newestSubmission`), `ReviewQueue` (`listReviewQueue` and
  `viewReviewItem`, both `POST_PUBLISH`, read-only transactions; Authors in one `MemberDirectory.find` per page, none
  when no row has an Author; Topics through `TopicStore.topicsOf`; `base` from `PostRevisions.lastPublished`), records
  `ReviewQueuePage`, `ReviewQueueItem`, `ReviewItemView` with `ReviewPost` and `ReviewBase`, `ReviewQueueController`
  (`Cache-Control: no-store`). No event, no audit entry, no new error code.
- API (operation ids): `listReviewQueue` (`page` ≥ 0, `size` 1–100, default 25; `400 VALIDATION_FAILED`),
  `viewReviewItem` (`404 NOT_FOUND` for a Post in any other state). `revisionNumber` is nullable (see deviations).
- Tests: `ReviewQueueTest` (one batched directory call per page, no call without Authors, paging bounds, unknown Post
  `404`), `ReviewQueueIT` (only `IN_REVIEW`, oldest submission first; a Post leaves on approve now, approve at a time
  and send back; the item's Author, newest submission and republication flag; paging; `size` 101, `page` -1 and a
  non-number `400`; Author, Moderator and Administrator without `mfa` `403`, no token `401`; a never-published item has
  no `base`; CMS-03's hand-over case (published, live edit, unpublished, draft edit, resubmitted) has the live edit,
  Revision 2, as `base` and Revision 3 as `revisionNumber`; Draft and unknown id `404`; a CMS-02 action after another
  Administrator acted is `409 POST_TRANSITION_INVALID` and the item is `404`).
- C frontend: `shared/diff/wordDiff.ts` (`wordDiff`, `htmlToText`, `WORD_CAP` 20 000, Myers' diff over words split at
  whitespace after trimming the common start and end; above `MAX_EDITS` 2 000 changed words one deleted and one
  inserted run), `shared/diff/WordDiffView.tsx` (`<ins>`/`<del>` text nodes; side by side with a notice above the cap),
  `shared/time/zonedTime.ts` (`toWallTime`, `fromWallTime`, `formatInZone` with `Intl` only),
  `features/admin/review/{api.ts,types.ts}` (`reviewKeys`, `useReviewQueue`, `useReviewItem`), `ReviewQueuePage`
  (`/admin/review`: title with a "Republication" tag, author, kind, submitted time) and `ReviewItemPage`
  (`/admin/review/:postId`: author, submitted time and revision, what it is compared with, the CMS-02 actions, the word
  diff of title, excerpt and body beside the rendered post); menu item "Review" behind `POST_PUBLISH`.
  `PostWorkflowActions` takes a post's `id`, `status` and `scheduledAt` only, plus optional `timeZone`, `onDone` and
  `onError`; the editor page is unchanged. After an action the page invalidates `['admin', 'review']` and returns to the
  queue; a `409 POST_TRANSITION_INVALID` replaces the actions with a warning and a link back and reloads the queue's
  lists; a `404` says the post is no longer in review.
- Frontend tests: `wordDiff.test.ts` (identical, insertion, deletion, replacement, whitespace only, empty base, the
  shortest edit, over `MAX_EDITS`, over the cap, `htmlToText`), `zonedTime.test.ts`, `ReviewQueuePage.test.tsx`,
  `ReviewItemPage.test.tsx` (marks, never published, approve now, approve at a time in the profile's zone, send back,
  another Administrator first, `404`).
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=content` (102 unit,
  65 IT), `spotless:check`, `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (467), `build`
  with the bundle check green.

Deviations and decisions:

- CMS-02's open follow-up, the time zone of "Approve at…": the review page uses the member's profile time zone
  (`GET /api/v1/me`, CODING_RULES "show in the member's time zone"), for the picker and for every time it shows; the
  picker's wall time is turned into UTC with `Intl` (no dayjs time-zone plugin). Until the profile has loaded, and on the
  editor page, the browser's zone stays (CMS-02's behaviour).
- `revisionNumber` is nullable and `submittedAt` falls back to the Post's `updated_at` for a Post submitted before
  CMS-03's migration, which has no `SUBMIT` Revision.
- `WordDiffView` lives in `shared/diff/` beside `wordDiff`, as both are generic; the spec named only the function's
  place. Words keep their punctuation (split at whitespace only), so "breakout." and "breakout" differ.
- The five endpoint cases: the business-rule conflict of these read-only endpoints is CMS-02's `409` on the actions,
  tested here through the queue.
