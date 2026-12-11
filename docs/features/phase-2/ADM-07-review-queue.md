# ADM-07 — Review queue

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Planned |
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

- [ ] Posts `IN_REVIEW` with the diff to the last published revision, approve/schedule/send back (the CMS-02 actions in one place)
- [ ] (hand-over from CMS-03) `base` is `PostRevisions.lastPublished(postId)`; `post.revisionNumber` and `submittedAt` are the newest `SUBMIT` revision; test: a once-published post, edited live, unpublished, edited and resubmitted shows the live-edit revision as base, not the draft's earlier revisions
- [ ] The list holds only `IN_REVIEW` posts, oldest submission first, with authors from one batched `MemberDirectory.find` and revisions in one query per page (no N+1); a post leaves it as soon as it is approved, scheduled or sent back (derived)
- [ ] The detail of a post in any other state is `404`; no endpoint of its own changes a post (derived)
- [ ] Word diff written in the project, no library (decision 28): `wordDiff(old, new)` in `shared/diff/` splits plain text (from the HTML) into words and marks inserted and deleted runs; shown for title, excerpt and body; inline when both texts together are at most 20 000 words, above that side by side without marks and a notice; with no `base` the whole post is shown as new (derived)
- [ ] Unit tests of `wordDiff`: identical, insertion, deletion, replacement, whitespace only, empty base, over the cap; component test that the three actions call CMS-02's endpoints and the queue refreshes (derived)
- [ ] Both an approve at a time and a send back keep CMS-02's rules (comment required, future time only); a `409 POST_TRANSITION_INVALID` because another Administrator acted first shows a message and reloads the queue (derived)
- [ ] Tests: queue contents and order, another state → `404`, forbidden (Author, Moderator; Administrator without `mfa`), paging bound, base for a never-published and a republished post (derived)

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
