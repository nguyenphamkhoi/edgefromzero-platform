# CMS-01 — Posts

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ common `html`, identity facade, frontend) |
| Status | Done |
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

- [x] Author creates and edits posts in the TipTap editor (ADR 0009): title ≤ 70, excerpt 50–160, kind `article`/`show-notes`/`gotcha` (gotcha requires `errorText`), topics ≥ 1, cover requires alt text, YouTube id, `repoRef` (git tag of the trading repo); the same rules as the old blog's frontmatter schema; sanitized on save
- [x] Limits in code and by constraint: title 1–70 (not blank), excerpt 50–160, `errorText` ≤ 200 and cleared for a kind other than `gotcha`, `youtubeId` 11 characters of `[A-Za-z0-9_-]`, `repoRef` ≤ 100 of `[A-Za-z0-9._/-]`, `coverAlt` ≤ 200 and required with `coverKey`, 1–5 topics (derived)
- [x] Topics are found or created by name (decision 15): slug = lower case, runs of characters outside `[a-z0-9]` → `-`, trimmed; two names with one slug are one topic; a name whose slug is empty is refused (derived)
- [x] Slug follows decision 15: made from the title (≤ 80, `-2`, `-3` on a clash), recomputed on a title change while `slug_frozen` is false; a clash lost under concurrency is `409 SLUG_TAKEN` through the `posts_slug_uq` name (derived)
- [x] `bodyHtml` goes through `HtmlSanitizer` (POST policy of ADR 0009) on every create and edit; `body_text` is jsoup's text of the result; over 300 000 characters is `400`; reads never sanitize again (derived)
- [x] `HtmlSanitizer` policies POST and FORUM exist with ADR 0009's allowlist (FORUM: 50 000 characters, `rel="noopener noreferrer nofollow ugc"` on links); an XSS list is tested on both: `<script>`, `onerror`, `javascript:` href, `<iframe>`, `style`, `data:` and external `img src`, `<svg>`, a `data-youtube-id` that is not 11 valid characters; sanitizing twice changes nothing (derived)
- [x] `coverKey` is accepted only as a stored key under `public/content/` (`StorageKey.parse(key, "content")`); anything else is `400` (derived; the picker comes with CMS-07)
- [x] A new post is a `DRAFT` owned by the caller (`author_id = sub`); an Author reads and edits only their own posts, another Author's post answers `404`; `POST_PUBLISH` holders read and edit all (derived)
- [x] Two edits with the same `version`: one wins, the other gets `409 POST_VERSION_CONFLICT` (multi-thread test) (derived)
- [x] Author data from `MemberDirectory.find(Set<UUID>)`, one batched call per list page; a post whose author was deleted shows `author: null` (derived)
- [x] `content.account-deletion` (`identity.user.deleted`): `author_id` → NULL, posts kept; `ContentDataExporter` adds the member's posts (title, excerpt, body, status, dates) to `content.json`; both idempotent (derived, decision 33)
- [x] Tests: each endpoint's five cases (success, validation, forbidden, another Author's post → `404`, conflict); a gotcha without `errorText` → `400`; `MemberDirectory.find` returns handle, display name, avatar URL, trust level, roles and active Mute; sanitizer unit tests without Spring (derived)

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

Slices A0 (common), A (content), B (identity) and C (frontend) done.

- A0 common: `common.html.HtmlSanitizer.sanitize(html, SanitizerPolicy)` → `SanitizedHtml(html, text)`, jsoup 1.24.1
  (`backend/pom.xml`, decision 4). Both policies allow `p h2 h3 h4 strong em u s ul ol li blockquote code pre br hr table
  thead tbody tr th td a img div`; `a[href]` http/https/mailto only (a relative href is dropped); `img[src]` only
  `/media/<module>/…/<name>.png|jpg`, plus `alt` (other images removed); `div[data-youtube-id]` with 11 characters of
  `[A-Za-z0-9_-]`, emptied (an invalid id removes the div), `div[data-callout]` `note|warning|tip` (any other div is
  unwrapped, its content kept); `class` only `language-<name>` on `pre > code`. POST: 300 000 characters, links without
  `rel`; FORUM: 50 000 characters, every link `rel="noopener noreferrer nofollow ugc"`. Over the limit:
  `400 VALIDATION_FAILED`. Output not pretty-printed; sanitizing twice changes nothing (tested).
- A content: migration `V202612110100__content_posts.sql` (`posts` with every DATABASE column, `topics`, `post_topics`;
  DATABASE §5). Packages `content.post` (domain `Post`, `PostContent`, `PostKind`, `PostStatus`, `PostBody`, `Slugs`;
  application `ManagePosts`, `PostStore`, `PostAuthorErasure`, `PostExport`, `PostErrorCode`; api `PostController`;
  infrastructure `JdbcPostStore`, `PostAccountDeletion`, `PostConfig`) and `content.topic` (`TopicName`, `Topic`,
  `TopicStore`, `JdbcTopicStore`). `ContentDataExporter` writes `{"posts": [{id, slug, title, excerpt, kind, bodyHtml,
  status, createdAt, updatedAt, publishedAt, firstPublishedAt}]}`; subscriber `content.account-deletion` sets
  `author_id` NULL (ARCHITECTURE §6.4).
- B identity: `identity.facade.MemberDirectory.find(Set<UUID>)` → `Map<UUID, Member(id, handle, displayName, avatarUrl,
  trustLevel, roles, mutedUntil)>`, one statement, live accounts only, at most 500 ids (`identity.directory`
  `JdbcMemberDirectory`); ARCHITECTURE §6.1.
- API (operation ids in `api.ts`): `createPost` (`POST /api/v1/posts`, `201`), `editPost` (`PUT /api/v1/posts/{id}`),
  `findPost` (`GET /api/v1/posts/{id}`), `searchStaffPosts` (`GET /api/v1/posts?scope&status&q&page&size`). New codes
  `SLUG_TAKEN`, `POST_VERSION_CONFLICT` (both 409); a bad cover key answers `400 STORAGE_KEY_INVALID`.
- Tests: `HtmlSanitizerTest` (XSS list and idempotence on both policies), `SlugsTest`, `PostContentTest`, `PostTest`,
  `TopicNameTest`, `ManagePostsTest` (fakes for the stores and the directory), `ContentDataExporterTest`, `PostsIT` (each
  endpoint's cases, MFA, constraints, the Slug constraint, two edits with one version, deleted Author, subscriber twice,
  exporter), `MemberDirectoryIT`. Content domain + application line coverage 99 %.
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=content` (73 unit, 18 IT),
  `-Dmodule=identity` (625 unit, 194 IT), `-Dmodule=common` (150 unit, 24 IT), `spotless:check`, `sh scripts/gen-api.sh`.
- C frontend: TipTap 3.35.2, pinned (`@tiptap/core`, `pm`, `react`, `starter-kit`, `extension-link`, `extension-image`,
  `extension-table`; decision 5). `shared/richtext/`: `RichTextView` (parses the server HTML inert with `DOMParser` and
  rebuilds it as React elements from ADR 0009's allowlist, never `dangerouslySetInnerHTML`; `div[data-youtube-id]` →
  `YouTubeLite`, `pre > code` → `CodeBlock`, `div[data-callout]` → a labelled `aside`), `YouTubeLite` (thumbnail from
  `i.ytimg.com`, `youtube-nocookie.com` iframe only after the click), `CodeBlock` (copy button), `youtube.ts`
  (`parseYouTubeId`), `LazyRichTextEditor` (the editor behind a dynamic import); `shared/richtext/editor/`:
  `RichTextEditor` (`variant` `post` | `forum`, toolbar with `aria-pressed` buttons, link and YouTube by prompt, a pasted
  YouTube link becomes the placeholder node) and `extensions.ts` (`YouTube` and `Callout` nodes, a link that keeps only
  `href` of http/https/mailto, headings h2–h4, tables, images parsed so stored ones survive; `forum` drops headings,
  tables, callouts and YouTube). Chunks: `vite.config.ts` puts TipTap, ProseMirror and `shared/richtext/editor` into
  `editor`, the other `shared/richtext` files into `richtext`; `check-bundles.mjs` also forbids `shared/richtext/editor`
  and `prosemirror-` on the public side. Admin (`features/admin/posts/`): `api.ts` (`postsKeys`, `useStaffPosts`,
  `usePost`, `useCreatePost`, `useEditPost`), `types.ts`, `schemas.ts` (zod limits equal to the API's), `PostsPage`
  (`/admin/posts`: scope switch behind `<Can perm="POST_PUBLISH">`, status filter, title search, paged table, a deleted
  author shown as the site) and `PostEditorPage` (`/admin/posts/new`, `/admin/posts/:id`: counters, kind, error text for
  a gotcha, topic chips, cover key read-only with alt text, YouTube link or id, repository tag, the lazy editor; saves with
  `version`; `409 POST_VERSION_CONFLICT` offers "Load the latest version"); menu "Posts" (`POST_WRITE`); English lines
  for `SLUG_TAKEN` and `POST_VERSION_CONFLICT`. Tests: `youtube`, `YouTubeLite`, `CodeBlock`, `RichTextView` (XSS list),
  `extensions` (output only allowlisted tags, forum variant), `RichTextEditor`, `schemas`, `PostsPage`,
  `PostEditorPage`, a `check-bundles` case for the editor folder.
- Verified 2026-12-11 (frontend, Linux cloud machine): `corepack pnpm format:check`, `lint`, `typecheck`, `test` (48
  files, 277 tests), `build` with the bundle check green.
- Deviations: (1) Posts are read and written with `JdbcTemplate` like every Phase 1 store, not JPA: the `version` column
  is checked by `UPDATE … WHERE id = ? AND version = ?` (the loser of a race gets `0` rows → `409`), so `@Version` and
  `@Table` are not used. (2) A cover key is checked by form only (`StorageKey.parse(key, "content")` and the public area);
  whether the file exists is CMS-07's check with `post_images`. (3) Topic names and slugs are at most 50 characters (no
  document gave a limit); the first spelling of a slug stays the Topic's name. (4) A title whose slug is empty (`"???"`)
  is `400`. (5) Text fields are trimmed; a blank optional field is null; `coverAlt` without `coverKey` is dropped.
  (6) `scope` and `status` are strings validated by the application, so an unknown value is `400 VALIDATION_FAILED`
  (not the framework's `MALFORMED_REQUEST`); the OpenAPI document still lists their values. (7) Topics in answers are
  sorted by name. (8) The account-deletion update does not change `version` or `updated_at`, so an open editor can still
  save. (9) The controller reads the account from `Authentication` (not `@AuthenticationPrincipal Jwt`), so the generated
  operations carry no `jwt` query parameter. (10, C) Withdrawn by the platform fix of the OpenAPI customiser after FRM-01: the
  generated `AuthorView` is an object again and `author` is `AuthorView | null`, so `features/admin/posts/types.ts`
  aliases the generated types (`PostAuthor` = `AuthorView`). (11, C) The editor
  adds no image (the picker is CMS-07's) and no code-language picker; a stored language class is kept. The cover key is
  shown read-only. TipTap writes `colgroup`/`col` and a `style` in tables, which the sanitizer removes. (12, C)
  `src/test/setup.ts` stubs `Range.getClientRects`/`getBoundingClientRect` for ProseMirror in jsdom.
- Hand-overs: (to FRM-03) `SanitizerPolicy.FORUM`; FRM-04 adds `blockquote[data-quote]` to it. (to CMS-07) the cover key
  check is `ManagePosts.checkCoverKey`; add the `post_images` existence check there. (to CMS-02) the `Post` aggregate
  (transitions go into `Post`; `PostStore.update` writes content columns only). (to FRM-03) `LazyRichTextEditor variant="forum"`
  (add the trust-level gates for images and YouTube there) and `RichTextView` for threads and replies. (to CMS-07) the
  cover picker and image insertion in the editor. (to CMS-12) `RichTextView` on the post page.
