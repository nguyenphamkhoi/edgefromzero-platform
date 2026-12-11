# FRM-03 — Threads

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Done |
| Depends on | FRM-01, CMS-01 (`HtmlSanitizer`, `MemberDirectory`, `RichTextEditor`) |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-03 |

Slices: A forum · C frontend (new lazy group `forum-write`)

## 1. Goal

A verified, unmuted Member starts a Thread in a Category and edits it; every visitor reads Threads, lists them by Category
and sees a view count. The Thread page leaves a slot for the Replies of FRM-04.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/forum/threads` | `FORUM_PARTICIPATE` | `{categoryId, title, bodyHtml}` | `201 {number, slug}` | `400 VALIDATION_FAILED`, `403 MEMBER_MUTED`, `403 CATEGORY_STAFF_ONLY`, `404 CATEGORY_NOT_FOUND` |
| PUT | `/api/v1/forum/threads/{number}` | `FORUM_PARTICIPATE` | `{title, bodyHtml, version}` | `200 {thread}` | `400`, `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND` (also another member's thread), `409 EDIT_WINDOW_CLOSED`, `409 CONFLICT` |
| GET | `/api/v1/public/forum/threads` | public | `category?` (slug), `sort` (`latest` default, `unanswered`), `page`, `size` (≤ 50, default 20) | `200 {items: [{number, slug, title, category, author, createdAt, lastReplyAt, replyCount, viewCount, pinned, locked, solved}], page, size, total}` | `400 VALIDATION_FAILED`, `404 CATEGORY_NOT_FOUND` |
| GET | `/api/v1/public/forum/threads/{number}` | public | — | `200 {number, slug, title, bodyHtml, category, author, createdAt, editedAt, pinned, locked, replyCount, viewCount, solved}` | `404 THREAD_NOT_FOUND` |
| POST | `/api/v1/public/forum/threads/{number}/views` | public | — | `204` (the view ping) | `404 THREAD_NOT_FOUND` |

`author` is `{id, handle, displayName, avatarUrl, trustLevel}` from one `MemberDirectory.find` call per page, or null for a
system thread. Method names: `startThread`, `editThread`, `listThreads`, `getThread`, `pingThreadView`.

## 3. Rules and acceptance criteria

- [x] Create (title 10–120, body), view at `/forum/t/<number>/<slug>` with paginated replies (20), list by category: latest, top (by reactions in a period), unanswered; edit by the author within 24 h, by Moderators always; view count; members only (verified, not muted)
- [x] Title 10–120 characters after trimming, plain text; body sanitized with the FORUM policy (ADR 0009), 1–50 000 characters, `first_body_text` from jsoup text; the number comes from `forum.thread_number_seq`; the slug follows the title (plan decision 15 rule, at most 80) and is regenerated when the title changes: the number is the key (derived)
- [x] Writers: `FORUM_PARTICIPATE` (verified email) and no active Mute read from `MemberDirectory` (`403 MEMBER_MUTED`, plan decisions 11, 12); guests read every `VISIBLE` thread; a category with `who_can_start STAFF` accepts only `FORUM_MODERATE` holders: `403 CATEGORY_STAFF_ONLY` (derived)
- [x] Edit window: the author edits while `now ≤ created_at + 24 h` (inclusive, `Clock`), then `409 EDIT_WINDOW_CLOSED`; `FORUM_MODERATE` always; any other member gets `404 THREAD_NOT_FOUND`; an edit sets `edited_at` and bumps nothing else; a moderator's edit of another member's thread writes audit `thread.edited` (derived)
- [x] The wrong slug in the URL still finds the thread (the number is the key): the response carries the canonical slug and the SPA replaces the URL (OPS-12 answers `301`) (derived)
- [x] Lists: `latest` orders by `last_reply_at` (equal to `created_at` before the first reply) newest first; `unanswered` lists threads with no reply, or in a Q&A category with no accepted answer; only `status VISIBLE` and not deleted; one page query, one count, one `MemberDirectory` call, no N+1 (derived)
- [x] The `sort=top` criterion is completed by FRM-06 (reactions do not exist yet): until then `sort=top` answers `400 VALIDATION_FAILED` (derived)
- [x] View ping: one request adds 1 to `view_count` with an atomic `UPDATE`, bots (a user-agent list in the forum module) add nothing, no de-duplication (plan decision 37); a hidden or unknown thread answers `404` (derived)
- [x] The thread page has a reply slot that FRM-04 fills and the reply count shown comes from `reply_count` (hand-over to FRM-04) (derived)
- [x] (hand-over from FRM-01) `GET /api/v1/public/forum/categories` returns each category's `threadCount` and `latest` from visible threads, and deleting a category with threads answers `409 CATEGORY_NOT_EMPTY`
- [x] `forum.facade.ThreadDirectory` (`byNumber(long)`, `byId(UUID)` → `{id, number, slug, title, excerpt, categorySlug, createdAt, replyCount}`, visible threads only) is the read other modules use; a hidden thread is not returned (derived)
- [x] `ForumDataExporter` returns the member's threads (number, title, category, body text, created); `forum.account-deletion` subscribes to `identity.user.deleted` with an inbox check, keeps threads, and is the hook later features extend with their deletions (plan decision 33) (derived)
- [x] Tests: the five endpoint cases; mute, staff-only category and window boundary with a fixed `Clock`; XSS payload in title and body stored safe; concurrent creates get distinct numbers; the subscriber twice has no extra effect (derived)

## 4. Data and events

DATABASE §6 `threads` (S, V, D) with every column the table lists: `number`, `slug`, `category_id` (fk `categories`),
`author_id` (nullable, no fk), `title`, `first_body_html`, `first_body_text`, `status` (`VISIBLE`/`HIDDEN`/`PENDING_APPROVAL`),
`pinned` (`NONE`/`CATEGORY`/`GLOBAL`), `locked`, `accepted_reply_id` (no fk until FRM-07), `reply_count`, `last_reply_at`,
`view_count`, `post_id`, `search_vector` (generated, title A and `first_body_text` B), plus `edited_at` (the "edited"
marker needs it: DATABASE §6 row to be amended by this feature). `threads_number_uq`, `threads_post_uq` (partial), index
(`category_id`, `last_reply_at DESC`), index (`author_id`, `created_at DESC`) where not deleted, GIN on `search_vector`;
sequence `forum.thread_number_seq`. Migration `V202612110800__forum_threads.sql`. No event published; subscribes to
`identity.user.deleted` (`forum.account-deletion`). Packages `forum.thread.{api,application,domain,infrastructure}`,
`forum.facade.ThreadDirectory`.

## 5. Security

`FORUM_PARTICIPATE` on writes, the mute read on every write, data-level edit check with `404` for another member. Body only
through `HtmlSanitizer` (FORUM policy); the title is plain text. Public queries filter on `status = 'VISIBLE'` and
`deleted_at IS NULL`. Audit: `thread.edited` for a moderator's edit of another member's thread (`after {number}`, no text).
Rate limits and the honeypot come with FRM-14. No personal data in logs.

## 6. Frontend

Public chunk: `/forum/c/<slug>` (`CategoryPage`: tabs Latest, Unanswered, pager of 20, "New thread" button gated by
`<Can perm="FORUM_PARTICIPATE">` and hidden in staff-only categories) and `/forum/t/<number>/<slug>` (`ThreadPage`: title,
author, `RichTextView`, counts, canonical-slug replace, view ping once per load, edit button inside the window, the reply
slot). New lazy group `forum-write` (`features/forum` composer, `RichTextEditor variant="forum"`): route `/forum/new?category=<slug>`
behind `RequireAuth`, and the edit dialog loaded on demand from the thread page; the public chunk never imports TipTap
(`check-bundles.mjs`). Error codes to `errorMessages.ts`. Tests: list tabs, composer validation, edit button visibility.

## 7. Result

Slices A (forum) and C (frontend) done.

- A forum: migration `V202612110800__forum_threads.sql` (`forum.thread_number_seq`; `threads` with every DATABASE
  column, `edited_at` and the generated `search_vector`; `threads_number_uq`, `threads_post_uq`, `threads_category_fk`,
  the three indexes of DATABASE §6 plus a partial index on `last_reply_at` for the list over every Category, GIN on
  `search_vector`; checks on slug, title, status, pin and counts). Package `forum.thread`: domain `Thread` (`start`,
  `editRight` → author/moderator or nothing, `EditWindowClosedException` after `created_at + 24 h`, `edit`,
  `clearAcceptedAnswer(replyId)`, `stored`), `ThreadContent` (title and slug rules), `ThreadStatus`, `Pinned`,
  `BotAgents`; application `ManageThreads` (`startThread`, `editThread`, audit `thread.edited`), `ReadThreads`
  (`listThreads`, `getThread`, `pingThreadView`), `ForumWriters` (the Mute read through `MemberDirectory`, for every
  forum write), `ThreadStore`, `ThreadErrorCode`, `ThreadExport`, `ForumMemberErasure`; api `ThreadController`;
  infrastructure `JdbcThreadStore`, `JdbcThreadDirectory` (`forum.facade.ThreadDirectory`: `byNumber`, `byId`, visible
  only, excerpt of 200 characters), `ForumAccountDeletion` (`forum.account-deletion`). `ForumDataExporter` returns
  `{"threads": [...]}`. Hand-over from FRM-01: `CategoryStore.activity()` (one query: count of visible threads and the
  latest one per Category) fills `threadCount` and `latest` of the public and admin lists; `deleteCategory` answers
  `409 CATEGORY_NOT_EMPTY` (checked first, and `threads_category_fk` translated when a thread is started meanwhile).
- API (operation ids): `startThread`, `editThread`, `listThreads`, `getThread`, `pingThreadView`. New codes
  `THREAD_NOT_FOUND` (404), `MEMBER_MUTED`, `CATEGORY_STAFF_ONLY` (403), `EDIT_WINDOW_CLOSED`, `CATEGORY_NOT_EMPTY` (409);
  a stale `version` is `409 CONFLICT`. Limits: title 10–120 after trimming, body ≤ 50 000 characters with some text,
  `size` 1–50 (default 20).
- Tests: `ThreadTest`, `ThreadContentTest`, `BotAgentsTest`, `ManageThreadsTest` (fixed clock moved to the window
  boundary, mute, staff-only, audit, XSS), `ReadThreadsTest` (sorts, filters, one directory call, bots),
  `ManageCategoriesTest` (counts, `CATEGORY_NOT_EMPTY`, the race), `ForumDataExporterTest`, `ThreadsIT` (22 cases: the
  five endpoints with their cases, unverified and muted members, staff-only Category, window closed for the author but
  not a moderator, XSS stored safe, eight concurrent creates with distinct numbers, ten concurrent pings all counted,
  counts and latest on `/forum`, `CATEGORY_NOT_EMPTY`, `ThreadDirectory`, the exporter, the subscriber delivered twice).
  Line coverage: `forum.thread.domain` and `forum.thread.application` 100 %, `forum.category.application` 99 %.
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=forum` (128 unit,
  40 IT), `spotless:check`, `sh scripts/gen-api.sh`.
- C frontend: `features/forum` `api.ts` (`forumKeys.threads`, `threadList`, `thread`; `useThreads`, `useThread`,
  `useThreadViewPing`, `useStartThread`, `useEditThread`), `types.ts`, `schemas.ts` (the API's limits), `threadRules.ts`
  (`threadPath`, `canEditThread`); public pages `CategoryPage` at `/forum/c/<slug>` (tabs Latest and Unanswered in the
  query string, pager of 20, "New thread" for `FORUM_PARTICIPATE`, hidden in staff-only Categories unless the member
  holds `FORUM_MODERATE`) and `ThreadPage` at `/forum/t/<number>/<slug>` (title, author, `RichTextView`, "edited",
  counts, canonical-slug replace, one view ping per load, Edit button, the replies section `#replies` as FRM-04's slot).
  New lazy group `forum-write` (`app/groups/forumWrite.tsx`, `ForumWriteGroup` in `lazyGroups.ts`): `NewThreadPage` at
  `/forum/new?category=<slug>` behind `RequireAuth` and `ThreadEditDialog`, both with `ThreadFields`
  (`LazyRichTextEditor variant="forum"`); the thread page loads the group only when Edit is pressed. "Forum" link in the
  public header (FRM-01 follow-up). Five lines in `errorMessages.ts`. Tests: `CategoryPage` (tabs, New thread
  visibility, missing Category), `ThreadPage` (render, ping once, canonical slug, edit button visibility, edit dialog),
  `NewThreadPage` (validation, start, missing Category, muted), `schemas` (schema, `canEditThread`, `threadPath`).
- Verified 2026-12-11 (frontend, Linux cloud machine): `corepack pnpm format:check`, `lint`, `typecheck`, `test` (63
  files, 387 tests), `build` with the bundle check green (`forumWrite` and `editor` are separate chunks).
- Deviations: (1) `ThreadView` also carries `version` (the edit sends it back), and `category` is
  `{id, slug, name, colour, qaMode}` in the view and the list item. (2) A title without a letter or digit of `[a-z0-9]`
  gets the slug `thread` instead of a refusal: the number is the key. Runs of white space in a title become one space.
  (3) A ping from a bot or without a `User-Agent` answers `204` and adds nothing; an unknown or hidden thread is `404`
  for bots too. (4) `unanswered` orders like `latest` (`last_reply_at` newest first); pinned threads are not lifted to
  the top (FRM-08 sets pins). (5) The admin list's `threadCount` counts visible threads like the public one, while
  `CATEGORY_NOT_EMPTY` refuses a Category with a thread of any status. (6) A member the directory does not know (a
  deleted account with a live token) gets `403 FORBIDDEN` on a write. (7) `forum.account-deletion` keeps the threads and
  their `author_id`; they show no author because `MemberDirectory` no longer answers the deleted account. (8) The export
  holds every thread the member started, whatever its status, with the Category's slug. (9, C) The edit button's
  24-hour window is judged when the page opens; the server checks on save. (10, C) The composer offers a Category select
  (preselected from `?category=`), listing staff-only Categories to moderators only; a member without
  `FORUM_PARTICIPATE` sees a notice to verify the email address.
- Hand-overs: (to FRM-04) the `#replies` section of `ThreadPage`, `ForumWriters.checkMayWrite` for every reply write,
  `ThreadStore`/`Thread` for `reply_count` and `last_reply_at`, `THREAD_NOT_FOUND`; (to FRM-06) the `sort` parameter of
  `ReadThreads.listThreads` (`top` answers `400` until then); (to FRM-07, FRM-08) `Thread.clearAcceptedAnswer(replyId)`
  (no store method writes `accepted_reply_id` yet); (to FRM-08) pinned ordering in the lists; (to FRM-10, FRM-11,
  FRM-12, FRM-13) `ForumMemberErasure.eraseMember` for their deletions; (to CMS-08) `ThreadDirectory` for
  `discussionOf(postId)`, `post_id` and `author_id NULL` for a system thread; (to OPS-12) the `301` for a wrong slug.
