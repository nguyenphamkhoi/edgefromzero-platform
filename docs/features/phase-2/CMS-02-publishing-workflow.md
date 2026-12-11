# CMS-02 — Publishing workflow

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Planned |
| Depends on | CMS-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-02 |

Slices: A content · C frontend

## 1. Goal

An Author submits a Post; an Administrator approves it now or at a time, sends it back with a Review comment, or unpublishes
it; a job publishes scheduled Posts. Only Published Posts are ever visible to the public.

## 2. API

All under `/api/v1/posts/{id}`, `mfa: true`. Each returns `200` with the post of CMS-01. Controller methods: `submitPost`,
`approvePost`, `sendBackPost`, `unpublishPost`.

| Method | Path | Access | Request | Errors (`code`) |
|---|---|---|---|---|
| POST | `/submit` | `POST_SUBMIT`, own post (`POST_PUBLISH` holders: any) | — | `400 VALIDATION_FAILED` (empty body), `403`, `404`, `409 POST_TRANSITION_INVALID`, `409 POST_VERSION_CONFLICT` |
| POST | `/approve` | `POST_PUBLISH` | `{publishAt?}` (absent = now) | `400 VALIDATION_FAILED` (`publishAt` not in the future), `403`, `404`, `409 POST_TRANSITION_INVALID`, `409 POST_VERSION_CONFLICT` |
| POST | `/send-back` | `POST_PUBLISH` | `{comment}` (1–1000 characters) | `400 VALIDATION_FAILED`, `403`, `404`, `409 POST_TRANSITION_INVALID` |
| POST | `/unpublish` | `POST_PUBLISH` | — | `403`, `404`, `409 POST_TRANSITION_INVALID` |

Transitions (the only ones): `DRAFT` → `IN_REVIEW` (submit); `UNPUBLISHED` → `IN_REVIEW` (submit); `IN_REVIEW` → `PUBLISHED`
(approve now) or `SCHEDULED` (approve at a time); `IN_REVIEW` or `SCHEDULED` → `DRAFT` (send back); `SCHEDULED` →
`PUBLISHED` (job); `PUBLISHED` → `UNPUBLISHED` (unpublish).

## 3. Rules and acceptance criteria

- [ ] States `DRAFT` → `IN_REVIEW` → `SCHEDULED` / `PUBLISHED` → `UNPUBLISHED`; an Author submits, an Administrator approves (publish now or at a time), sends back with a comment, or unpublishes; the scheduled job publishes within a minute; invalid transitions `409`; every transition audited; drafts and scheduled posts never appear in any public answer
- [ ] The state machine lives in the `Post` aggregate; a unit test runs every (state, action) pair and accepts exactly the transitions above, the rest throw `POST_TRANSITION_INVALID` (derived)
- [ ] Approve now sets `status = PUBLISHED`, `published_at = now` (the injected `Clock`), `first_published_at` when null, `slug_frozen = true`, clears `scheduled_at`; approve at a time sets `SCHEDULED` and `scheduled_at` (UTC), nothing is public yet (derived)
- [ ] Job `content.publish-scheduled` (every minute, cron from `platform.content.publish-scheduled-cron`, tests disable it, `@SchedulerLock`): publishes up to 100 due posts per run, each in its own transaction with the same effects as approve now; running twice in a row publishes nothing twice (derived, ARCHITECTURE §11)
- [ ] Send back needs a comment (blank → `400`); the post returns to `DRAFT`; the comment is handed to the revision hook (CMS-03 stores it) and is in the audit entry's `after.comment` (derived)
- [ ] Edit rule: `IN_REVIEW` and `SCHEDULED` posts cannot be edited (`409 POST_NOT_EDITABLE` on `PUT /api/v1/posts/{id}`); an edit of a `PUBLISHED` post is live at once, sets `updated_content_at = now` and calls the revision hook with `EDIT_PUBLISHED` (derived)
- [ ] Audit actions written in the business transaction with `AuditRecorder.record("content", …)`: `post.submitted`, `post.sent-back`, `post.scheduled` (`after.scheduledAt`), `post.published` (actor `system` when the job did it), `post.unpublished`; target `post`/id, `before`/`after` hold the status (derived)
- [ ] `content.facade.PostDirectory` answers only `PUBLISHED` posts (`findPublishedByIds`, `findPublishedBySlug`) with the whole record of plan decision 40: `id`, `slug`, `title`, `excerpt`, `kind`, `errorText`, `coverKey`, `coverAlt`, `authorId` (null for a deleted Author), `publishedAt`, `updatedContentAt`; later features add methods, never fields; a test makes one post in each of the five states and expects only the published one (derived; hand-over to CMS-08, NTF-05, NTF-07, OPS-12)
- [ ] Two concurrent approvals of one post: exactly one succeeds, the other is `409`, and one `content.post.published` event exists (multi-thread test) (derived)
- [ ] (hand-over to CMS-03) `PostRevisionHook` has three methods, each called in the transaction of the change: `onSubmitted(post)` (submit), `onPublishedEdit(post)` (each edit of a `PUBLISHED` post) and `onSentBack(post, comment)` (send back); a failing hook rolls the change back; a no-op bean is the default until CMS-03, so until then the comment lives only in the audit entry (derived, plan decision 45)
- [ ] (hand-over to CMS-06) the first publication sets `slug_frozen`; a test publishes, unpublishes, resubmits and publishes again and sees `first_published_at` unchanged and `firstPublication` true only the first time (derived)
- [ ] Tests: each endpoint's five cases; Author submitting another Author's post → `404`; Moderator or Author on `/approve` → `403`; a past `publishAt` → `400` (derived)

## 4. Data and events

Migration `backend/src/main/resources/db/migration/content/V202612110600__content_posts_workflow.sql`: partial index
`posts_scheduled_idx` on (`scheduled_at`) where `status = 'SCHEDULED'`, and `posts_scheduled_chk` (`status = 'SCHEDULED'`
⇒ `scheduled_at` not null). No new column (CMS-01 created them).

Events published, `OutboxPublisher` in the same transaction (ARCHITECTURE §6.4): `content.post.published` v1 `{postId, slug,
firstPublication, publishedAt}` on approve now and by the job; `content.post.unpublished` v1 `{postId}`. No event on
submit, send back or scheduling. Subscribers arrive with CMS-08. Audit: `content.audit.recorded` as above.

## 5. Security

`POST_SUBMIT` and `POST_PUBLISH`, both staff permissions: `mfa: true` required. An Author can submit only their own post
(`404` otherwise); approve, send back and unpublish are Administrator-only. Every transition is audited, including the
job's. The public never reads `content.posts` directly: `PostDirectory` and CMS-12's queries filter `status = 'PUBLISHED'`.

## 6. Frontend

`PostWorkflowActions` component on `PostEditorPage` (reused by ADM-07), each button behind `<Can perm>`: Submit for review
(Author), Approve now, Approve at… (date-time picker in the member's time zone, sent as UTC), Send back (dialog with the
required comment), Unpublish (confirmation); a status tag, a "scheduled for" line, the `409` messages mapped in
`errorMessages.ts`; the editor is read-only in `IN_REVIEW` and `SCHEDULED`. Posts list gets the status filter values.
Chunk: `admin`.

## 7. Result
