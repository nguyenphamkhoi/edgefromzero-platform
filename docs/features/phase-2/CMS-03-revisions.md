# CMS-03 — Revisions

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Done |
| Depends on | CMS-02 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-03 |

Slices: A content · C frontend

## 1. Goal

Every submit and every edit of a published Post leaves a Revision; an Author or an Administrator lists and views the
Revisions of a Post and restores one as a new change. The send-back Review comment is kept on the Revision.

## 2. API

Under `/api/v1/posts/{id}/revisions`, `mfa: true`, access `POST_WRITE` on an own post (`POST_PUBLISH` holders: any); another
Author's post answers `404`. Controller methods: `listPostRevisions`, `viewPostRevision`, `restorePostRevision`.

| Method | Path | Request | Success | Errors (`code`) |
|---|---|---|---|---|
| GET | `/api/v1/posts/{id}/revisions` | `page`, `size` (≤ 100, default 25) | `200 {items: [{number, reason, title, createdAt, createdBy: {id, handle, displayName} \| null, hasReviewComment}], page, size, total}`, newest first | `403`, `404` |
| GET | `/api/v1/posts/{id}/revisions/{number}` | — | `200 {number, reason, title, excerpt, bodyHtml, reviewComment, createdAt, createdBy}` | `403`, `404` |
| POST | `/api/v1/posts/{id}/revisions/{number}/restore` | `{version}` (the post's) | `200` post of CMS-01 | `403`, `404`, `409 POST_NOT_EDITABLE`, `409 POST_VERSION_CONFLICT` |

## 3. Rules and acceptance criteria

- [x] A revision on every submit and every edit of a published post (who, when, title, excerpt, body); list and view revisions; restore a revision as a new draft change
- [x] (hand-over from CMS-02) `PostRevisionHook` is implemented here: `onSubmitted` writes reason `SUBMIT`, `onPublishedEdit` writes `EDIT_PUBLISHED`, `onSentBack` stores the comment (next criterion), all in the transaction of the change (a failed insert rolls the change back); a plain edit of a `DRAFT` or `UNPUBLISHED` post writes none
- [x] `number` counts from 1 per post with no gap (`post_revisions_post_number_uq` backs it); the revision holds the title, excerpt and sanitized `body_html` as saved; `created_by`/`created_at` are the who and when (derived)
- [x] Restore copies the revision's title, excerpt and body into the post through the same edit method (re-sanitized, slug rule of CMS-01 unchanged), allowed in `DRAFT`, `UNPUBLISHED` and `PUBLISHED`; it writes a new revision with reason `RESTORE`; in `IN_REVIEW` or `SCHEDULED` it is `409 POST_NOT_EDITABLE`; restoring a revision of a `PUBLISHED` post is a live edit (`updated_content_at` set) (derived)
- [x] Send back stores the comment as `review_comment` on the newest `SUBMIT` revision of the post; the post response gains `reviewComment` (that comment while the post is `DRAFT`, else null) (derived)
- [x] `PostRevisions.lastPublished(postId)` (content-internal, for ADM-07) returns the newest revision other than `PREVIEW` with `created_at <= greatest(published_at, updated_content_at)` and only for a post with `first_published_at` set; for a never-published post it is empty; tests: publish, edit live, unpublish, edit draft, resubmit, send back, resubmit: the answer stays the revision that was live (derived)
- [x] `PostRevisions.latestNumber(postId)` and `find(postId, number)` exist for CMS-15 (derived)
- [x] `ContentDataExporter` adds each revision of the member's posts to their entry in `content.json` (derived, decision 33); revisions stay with the post when the Author is deleted
- [x] Tests: list and view paging and order, another Author's post → `404`, unknown number → `404`, restore success, restore in `IN_REVIEW` → `409`, restore with an old `version` → `409`, hook failure rolls back the submit (derived)

## 4. Data and events

Migration `backend/src/main/resources/db/migration/content/V202612111200__content_post_revisions.sql`: `content.post_revisions`
(S: `post_id` foreign key and index, `number`, `title` ≤ 70, `excerpt`, `body_html`, `reason` with `post_revisions_reason_chk`
(`SUBMIT`/`EDIT_PUBLISHED`/`RESTORE`/`PREVIEW`/`IMPORT`: every value of DATABASE §5, `PREVIEW` written by CMS-15 and
`IMPORT` by Phase 4, plan decision 45), `review_comment` ≤ 1000; `post_revisions_post_number_uq` on
(`post_id`, `number`)). No event, no new audit action (the transitions are audited by CMS-02; a restore is a post edit).
Gives: (to ADM-07) `lastPublished`; (to CMS-15) `latestNumber`, `find` and the `PREVIEW` reason (no migration of its own
for it).

## 5. Security

`POST_WRITE` with the own-post check (`POST_PUBLISH` holders see all), `mfa: true`. Revision bodies are sanitized HTML,
shown only through `RichTextView`. A revision is never deleted by a request.

## 6. Frontend

`admin` chunk, inside `PostEditorPage`: a "Revisions" panel (paged list: number, reason label, who, when), a viewer showing
the revision with `RichTextView` and its Review comment, a "Restore" button with a confirmation (disabled while the post is
`IN_REVIEW` or `SCHEDULED`) that reloads the editor on success; a banner "Sent back" with the Review comment on a `DRAFT`
that has one. `features/admin/posts/api.ts` gets the revision hooks and key factory; invalidates the post and its
revisions after a restore.

## 7. Result

Slices A (content) and C (frontend) done.

- A content: migration `V202612111200__content_post_revisions.sql` (`content.post_revisions`, S columns, `post_id` with
  `post_revisions_post_fk` `ON DELETE CASCADE`, `number` ≥ 1, `title` ≤ 70, `excerpt` ≤ 160, `body_html`,
  `post_revisions_reason_chk` with all five reasons, `review_comment` ≤ 1000 and not blank,
  `post_revisions_post_number_uq`; DATABASE §5). Domain: `PostRevision`, `RevisionReason`. Application:
  `PostRevisionStore` (`JdbcPostRevisionStore`: `append` numbers in the insert, `max + 1`, serialised by the post's own
  conditional update; `commentNewestSubmit`; `newestSubmitComment`; `page`/`count` without the body; `find`;
  `latestNumber`; `lastPublished` in one join; `ofAuthor` for the export), `StoredPostRevisionHook` replaces
  `NoOpPostRevisionHook` (`MANDATORY` transaction; the Revision's `created_at` is the post's `updated_at` of the change,
  so a live edit's Revision equals `updated_content_at`), `PostRevisions` (`listPostRevisions`, `viewPostRevision`,
  `POST_WRITE` with the own-post check through the new body-free `PostStore.reachableBy`; content-internal
  `lastPublished`, `latestNumber`, `find`), `ManagePosts.restorePostRevision` (the shared private `edit` of
  `editPost`: version check, Slug rule, re-sanitizing, Topics and the other fields kept; then `onRestored`),
  `PostView.reviewComment` (read only for a Draft), `PostExport` adds each post's `revisions` (number, reason, title,
  excerpt, body, review comment, time; no account id) with one extra query.
- API (operation ids): `listPostRevisions` (`page` ≥ 0, `size` 1–100, default 25), `viewPostRevision`,
  `restorePostRevision` (`{version}`); `PostView` gains `reviewComment`. No new error code.
- Hand-overs: (to ADM-07) `PostRevisions.lastPublished(postId)`; (to CMS-15) `PostRevisions.latestNumber`, `find`, and
  `PostRevisionStore.append(post, RevisionReason.PREVIEW, actor, at)` to write a `PREVIEW` Revision.
- Tests: `PostRevisionsTest` (paging, who in one directory call, `system` and deleted accounts as null, refusals),
  `ManagePostsTest` (restore in Draft and Published, refusals, the Review comment only while Draft, export with
  Revisions), `PostRevisionsIT` (the hook's Revisions with who, when, sanitized body and no Revision for a plain draft
  edit; list paging and order; view; another Author `404`, unknown number `404`, Member `403`, size 101 and a missing
  `version` `400`; restore in Draft and Published (live, the last published Revision); restore in review `409
  POST_NOT_EDITABLE`, old version `409 POST_VERSION_CONFLICT`; send back twice stores each comment on its `SUBMIT`
  Revision; `lastPublished` through publish, live edit, unpublish, draft edit, resubmit, send back, resubmit and a
  `PREVIEW` row; the export), `PostWorkflowIT`'s failing hook still rolls the submit back.
- C frontend: `features/admin/posts/components/PostRevisionsPanel` on `PostEditorPage` (paged table: number, reason
  label, who, when; a viewer with the Revision's title, excerpt, body through `RichTextView` and its Review comment; a
  Restore button, disabled In review and Scheduled, with a confirmation that reloads the editor's form on success); a
  "Sent back" banner with the Review comment on a Draft; hooks `usePostRevisions`, `usePostRevision`,
  `useRestorePostRevision` with keys `postsKeys.revisions|revisionList|revision`; every post mutation now also
  invalidates the post's Revisions; `REASON_LABELS` in `types.ts`.
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=content` (98 unit, 58 IT,
  coverage gate green), `spotless:check`, `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`
  (413), `build` with the bundle check green.

Deviations:

- `PostRevisionHook`'s methods take the acting account (`actorId`), and the hook gains `onRestored`: a Revision's who
  is the account of the change, which the CMS-02 signatures did not carry.
- No separate `post_id` index: `post_revisions_post_number_uq` (`post_id`, `number`) serves every read.
- `createdBy` reuses `AuthorView` (`id`, `handle`, `displayName`, plus the nullable `avatarUrl`).
- A Post submitted before this migration has no `SUBMIT` Revision; its send back still succeeds and the comment stays
  only in the audit entry.
