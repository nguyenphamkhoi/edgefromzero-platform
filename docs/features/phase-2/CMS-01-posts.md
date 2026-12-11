# CMS-01 — Posts

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ common `html`, identity facade, frontend) |
| Status | Planned |
| Depends on | P0 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-01 |

Slices: A0 common (`HtmlSanitizer`, jsoup) · A content · B identity (`MemberDirectory.find`) · C frontend

## 1. Goal

An Author writes and edits Posts in the rich-text editor; a Post is saved as a Draft with the old blog's rules, its body
sanitized on the server. An Administrator sees and edits every Post.

## 2. API

Author editing lives under `/api/v1/posts` (plan decision 14); `mfa: true` on every call (staff permission).

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/posts` | `POST_WRITE` | `{title, excerpt, kind, errorText?, bodyHtml, topics: [name], coverKey?, coverAlt?, youtubeId?, repoRef?}` | `201` post (below) | `400 VALIDATION_FAILED`, `403`, `409 SLUG_TAKEN` |
| PUT | `/api/v1/posts/{id}` | `POST_WRITE`, own post (`POST_PUBLISH` holders: any) | the same fields + `version` | `200` post | `400 VALIDATION_FAILED`, `403`, `404`, `409 POST_VERSION_CONFLICT`, `409 SLUG_TAKEN` |
| GET | `/api/v1/posts/{id}` | `POST_WRITE`, own post (`POST_PUBLISH` holders: any) | — | `200` post | `403`, `404` |
| GET | `/api/v1/posts` | `POST_WRITE` | `scope` (`mine` default, `all` needs `POST_PUBLISH`), `status?`, `q?` (title contains, case-insensitive), `page`, `size` (≤ 100, default 25) | `200 {items, page, size, total}`, newest `updated_at` first | `400 VALIDATION_FAILED`, `403` |

Post: `{id, slug, title, excerpt, kind, errorText, bodyHtml, topics: [{slug, name}], status, coverKey, coverAlt, youtubeId,
repoRef, author: {id, handle, displayName, avatarUrl} | null, publishedAt, scheduledAt, firstPublishedAt, slugFrozen,
updatedContentAt, createdAt, updatedAt, version}`; list items omit `bodyHtml`. Controller methods are named for the use
case (`createPost`, `editPost`, `findPost`, `searchStaffPosts`).

## 3. Rules and acceptance criteria

- [ ] Author creates and edits posts in the TipTap editor (ADR 0009): title ≤ 70, excerpt 50–160, kind `article`/`show-notes`/`gotcha` (gotcha requires `errorText`), topics ≥ 1, cover requires alt text, YouTube id, `repoRef` (git tag of the trading repo); the same rules as the old blog's frontmatter schema; sanitized on save
- [ ] Limits in code and by constraint: title 1–70 (not blank), excerpt 50–160, `errorText` ≤ 200 and cleared for a kind other than `gotcha`, `youtubeId` 11 characters of `[A-Za-z0-9_-]`, `repoRef` ≤ 100 of `[A-Za-z0-9._/-]`, `coverAlt` ≤ 200 and required with `coverKey`, 1–5 topics (derived)
- [ ] Topics are found or created by name (decision 15): slug = lower case, runs of characters outside `[a-z0-9]` → `-`, trimmed; two names with one slug are one topic; a name whose slug is empty is refused (derived)
- [ ] Slug follows decision 15: made from the title (≤ 80, `-2`, `-3` on a clash), recomputed on a title change while `slug_frozen` is false; a clash lost under concurrency is `409 SLUG_TAKEN` through the `posts_slug_uq` name (derived)
- [ ] `bodyHtml` goes through `HtmlSanitizer` (POST policy of ADR 0009) on every create and edit; `body_text` is jsoup's text of the result; over 300 000 characters is `400`; reads never sanitize again (derived)
- [ ] `HtmlSanitizer` policies POST and FORUM exist with ADR 0009's allowlist (FORUM: 50 000 characters, `rel="noopener noreferrer nofollow ugc"` on links); an XSS list is tested on both: `<script>`, `onerror`, `javascript:` href, `<iframe>`, `style`, `data:` and external `img src`, `<svg>`, a `data-youtube-id` that is not 11 valid characters; sanitizing twice changes nothing (derived)
- [ ] `coverKey` is accepted only as a stored key under `public/content/` (`StorageKey.parse(key, "content")`); anything else is `400` (derived; the picker comes with CMS-07)
- [ ] A new post is a `DRAFT` owned by the caller (`author_id = sub`); an Author reads and edits only their own posts, another Author's post answers `404`; `POST_PUBLISH` holders read and edit all (derived)
- [ ] Two edits with the same `version`: one wins, the other gets `409 POST_VERSION_CONFLICT` (multi-thread test) (derived)
- [ ] Author data from `MemberDirectory.find(Set<UUID>)`, one batched call per list page; a post whose author was deleted shows `author: null` (derived)
- [ ] `content.account-deletion` (`identity.user.deleted`): `author_id` → NULL, posts kept; `ContentDataExporter` adds the member's posts (title, excerpt, body, status, dates) to `content.json`; both idempotent (derived, decision 33)
- [ ] Tests: each endpoint's five cases (success, validation, forbidden, another Author's post → `404`, conflict); a gotcha without `errorText` → `400`; `MemberDirectory.find` returns handle, display name, avatar URL, trust level, roles and active Mute; sanitizer unit tests without Spring (derived)

## 4. Data and events

Migration `backend/src/main/resources/db/migration/content/V202612110100__content_posts.sql` (DATABASE §5, every column of the
tables it creates, decision 3): `content.posts` (S, V: all columns incl. `search_vector` generated, ADR 0015; constraints
`posts_slug_uq`, `posts_kind_chk`, `posts_status_chk`, `posts_gotcha_error_chk`, `posts_cover_alt_chk`; GIN `posts_search_idx`;
indexes (`status`, `published_at DESC`) and `author_id`), `content.topics` (`topics_slug_uq`), `content.post_topics`
(composite key, foreign keys inside the schema). `author_id` allows NULL. Later features fill `slug_frozen`,
`first_published_at`, `scheduled_at`, `updated_content_at`, `source_hash`.

Events: none published. Subscribed: `identity.user.deleted` (`content.account-deletion`, inbox-checked). Facade built here:
`identity.facade.MemberDirectory.find(Set<UUID>)` (decision 7). Gives: (to FRM-03) the FORUM policy and `RichTextEditor
variant="forum"`; (to CMS-07) the cover-key check; (to CMS-02) the `Post` aggregate. No audit entry on create or edit.

## 5. Security

`POST_WRITE` (Authors, Administrators) with `mfa: true`; `POST_PUBLISH` widens reads and edits to every post. The own-post
check is in the application method (another Author → `404`). `HtmlSanitizer` is the only way `*_html` is written. Editor
output is never trusted: the server re-sanitizes. No personal data in logs.

## 6. Frontend

Dependencies: TipTap `@tiptap/*` packages pinned, only in the `editor` chunk (decision 5). Shared pieces in `shared/richtext/`:
`RichTextEditor` (`variant="post"` here, `"forum"` for FRM-03; toolbar, YouTube-link paste → `data-youtube-id` node,
callout node), `RichTextView` (sanitized HTML, copy button on code blocks via `CodeBlock`, `YouTubeLite` iframe on click
only), in the public chunk without any editor import (bundle check). Admin group: menu "Posts" behind `<Can perm="POST_WRITE">`;
`/admin/posts` (`PostsPage`: scope switch for `POST_PUBLISH`, status filter, paged table) and `/admin/posts/new`,
`/admin/posts/:id` (`PostEditorPage`, lazy-loads the editor chunk: title and excerpt counters, kind select, error text for
a gotcha, topic chips, cover with alt text, YouTube id, repo tag, save with version, conflict message). `features/admin/posts/{api.ts,types.ts,schemas.ts}`
with zod limits equal to the API's, `noValidate` forms, English error messages for the new codes.

## 7. Result
