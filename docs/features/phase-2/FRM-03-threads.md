# FRM-03 — Threads

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Planned |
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

- [ ] Create (title 10–120, body), view at `/forum/t/<number>/<slug>` with paginated replies (20), list by category: latest, top (by reactions in a period), unanswered; edit by the author within 24 h, by Moderators always; view count; members only (verified, not muted)
- [ ] Title 10–120 characters after trimming, plain text; body sanitized with the FORUM policy (ADR 0009), 1–50 000 characters, `first_body_text` from jsoup text; the number comes from `forum.thread_number_seq`; the slug follows the title (plan decision 15 rule, at most 80) and is regenerated when the title changes: the number is the key (derived)
- [ ] Writers: `FORUM_PARTICIPATE` (verified email) and no active Mute read from `MemberDirectory` (`403 MEMBER_MUTED`, plan decisions 11, 12); guests read every `VISIBLE` thread; a category with `who_can_start STAFF` accepts only `FORUM_MODERATE` holders: `403 CATEGORY_STAFF_ONLY` (derived)
- [ ] Edit window: the author edits while `now ≤ created_at + 24 h` (inclusive, `Clock`), then `409 EDIT_WINDOW_CLOSED`; `FORUM_MODERATE` always; any other member gets `404 THREAD_NOT_FOUND`; an edit sets `edited_at` and bumps nothing else; a moderator's edit of another member's thread writes audit `thread.edited` (derived)
- [ ] The wrong slug in the URL still finds the thread (the number is the key): the response carries the canonical slug and the SPA replaces the URL (OPS-12 answers `301`) (derived)
- [ ] Lists: `latest` orders by `last_reply_at` (equal to `created_at` before the first reply) newest first; `unanswered` lists threads with no reply, or in a Q&A category with no accepted answer; only `status VISIBLE` and not deleted; one page query, one count, one `MemberDirectory` call, no N+1 (derived)
- [ ] The `sort=top` criterion is completed by FRM-06 (reactions do not exist yet): until then `sort=top` answers `400 VALIDATION_FAILED` (derived)
- [ ] View ping: one request adds 1 to `view_count` with an atomic `UPDATE`, bots (a user-agent list in the forum module) add nothing, no de-duplication (plan decision 37); a hidden or unknown thread answers `404` (derived)
- [ ] The thread page has a reply slot that FRM-04 fills and the reply count shown comes from `reply_count` (hand-over to FRM-04) (derived)
- [ ] (hand-over from FRM-01) `GET /api/v1/public/forum/categories` returns each category's `threadCount` and `latest` from visible threads, and deleting a category with threads answers `409 CATEGORY_NOT_EMPTY`
- [ ] `forum.facade.ThreadDirectory` (`byNumber(long)`, `byId(UUID)` → `{id, number, slug, title, excerpt, categorySlug, createdAt, replyCount}`, visible threads only) is the read other modules use; a hidden thread is not returned (derived)
- [ ] `ForumDataExporter` returns the member's threads (number, title, category, body text, created); `forum.account-deletion` subscribes to `identity.user.deleted` with an inbox check, keeps threads, and is the hook later features extend with their deletions (plan decision 33) (derived)
- [ ] Tests: the five endpoint cases; mute, staff-only category and window boundary with a fixed `Clock`; XSS payload in title and body stored safe; concurrent creates get distinct numbers; the subscriber twice has no extra effect (derived)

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
