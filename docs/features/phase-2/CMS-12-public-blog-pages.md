# CMS-12 — Public blog pages

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend, deploy) |
| Status | Done |
| Depends on | CMS-02, NTF-06 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-12 |

Slices: A content · C frontend · D deploy

## 1. Goal

A guest reads the blog at the old site's URLs: the home page, the paginated post list and each post with its reading aids.
This feature builds `/`, `/posts/`, the post page and the URL rules; the other pages of the criterion are built by the
feature that owns their data (plan §4 item 8).

## 2. API

Both endpoints are public and return published posts only. Page shape `{items, page, size, total}` (`page` from 0, `size` 1–100,
default 20), newest `published_at` first.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/posts` (`listPublicPosts`) | public | `page`, `size` | `200` page of `PostSummary {slug, title, displayTitle, kind, excerpt, coverUrl, coverAlt, topics: [{slug, name}], publishedAt, readingMinutes}` | `400 VALIDATION_FAILED` |
| GET | `/api/v1/public/posts/{slug}` (`viewPublicPost`) | public | — | `200 PublicPost` = summary plus `errorText`, `bodyHtml`, `youtubeId`, `repoRef`, `repoUrl`, `updatedAt`, `author {handle, displayName, avatarUrl}` (null: shown as the site) | `404 NOT_FOUND` (unknown, Draft, In review, Scheduled, Unpublished); `301` for an old slug is added by CMS-06 |

CMS-04, CMS-08 and CMS-13 add `series`, the discussion endpoint and the view ping to this page through the slots below.

## 3. Rules and acceptance criteria

- [x] `/`, `/posts/`, `/posts/<slug>/`, `/series/<slug>/`, `/topics/<slug>/`, `/gotchas/`, `/about/`, `/subscribe/`, `/search/` exactly as the old site's URLs (trailing slash canonical, the other form redirects); post page: reading time, table of contents from h2/h3, YouTube lite (iframe on click only), copy button on code blocks, callouts, `[t=m:ss]` timestamp links, repo tag link, series navigation, published and updated dates
- [x] Built here: `/`, `/posts/`, `/posts/<slug>/` and the redirect rule for every path of the criterion (plus `/privacy/` and `/terms/`); `/series/` (CMS-04), `/topics/` and `/gotchas/` (CMS-05), `/about/` (CMS-18), `/subscribe/` (NTF-06), `/search/` (CMS-09) and the series navigation (CMS-04) arrive with their features (derived)
- [x] Only `status = 'PUBLISHED'` posts are in either answer; a Draft, In review, Scheduled or Unpublished slug answers `404` and a published slug answers `200` (derived, content rules)
- [x] Reading time is `max(1, round(words / 220))` from `body_text`, computed once in the domain and returned as `readingMinutes` (derived, plan §2)
- [x] Authors of one page are read with one `MemberDirectory.find(Set<UUID>)` call; a null `author_id` shows the site (derived, B4)
- [x] `repoUrl` is `<platform.content.trading-repo-url>/tree/<url-encoded repoRef>`, null without `repoRef`; the base is configuration (`TRADING_REPO_URL`, default the old site's repository), documented in `.env.example` and `LOCAL_DEVELOPMENT.md` (derived)
- [x] The table of contents lists h2 and h3 of the body, built in the browser with unique heading ids (`-2` suffix on a clash); shown when there are two or more entries; a heading's `[t=m:ss]` marker is removed from its text and from the table (derived)
- [x] `[t=m:ss]` (also `[t=h:mm:ss]`) at the end of a heading becomes a "▶ m:ss" link to `https://www.youtube.com/watch?v=<youtubeId>&t=<s>s`; without a `youtubeId` the marker is removed and no link is drawn; parsing is one pure function with unit tests (derived, old blog's `parseTimestamp`)
- [x] The body renders only through `RichTextView`; a `div[data-youtube-id]` placeholder renders `YouTubeLite` (thumbnail from `i.ytimg.com`, no `youtube-nocookie.com` request before the click); code blocks render `CodeBlock` with the copy button; callouts render with the style the POST sanitizer policy allows (derived, CODING_RULES)
- [x] Published date and, when `updatedAt` is later, an "Updated" date are shown with `<time datetime>`; the `/posts/` page pages with `Pager`; the home page shows the five newest posts and a "Read the latest" link (derived)
- [x] Router: each of these paths without its trailing slash redirects client-side (`replace`) to the slash form; Caddy answers `301` with the query string kept for `/posts/<slug>`, `/series/<slug>`, `/topics/<slug>`, `/gotchas`, `/about`, `/privacy`, `/terms`, `/subscribe`, `/search`; `/subscribe/confirm`, `/forum/**` and every other path are untouched (derived, decision 16)
- [x] (hand-over from NTF-06) `SubscribeForm` appears under every post; (to CMS-04, CMS-08, CMS-13) the post page has named slots `series`, `discussion` and a `useViewPing` call site that render nothing until those features fill them
- [x] Tests: domain `ReadingTime`; integration tests for both endpoints (published, each non-published status `404`, paging bounds `400`, author null, page of 25 uses a fixed number of queries); Vitest for `parseTimestamp`, table of contents ids, `PostBody` (YouTube placeholder, callout, no-`youtubeId` marker), `PostPage` slots and trailing-slash redirects; the Caddyfile checked with `caddy validate` in the proxy image (run by hand, noted in Result)

## 4. Data and events

Schema `content`: reads `posts`, `topics`, `post_topics` (all CMS-01). No new table. Migration `V202612111100__content_posts_public_index.sql`
(prefix `V2026121111`) only if CMS-01 has not built the index (`status`, `published_at DESC`) of DATABASE §5. No event.
Config `platform.content.trading-repo-url`.

## 5. Security

Anonymous reads; published posts only (CODING_RULES content rules); no draft title or slug leaks through `404` bodies or
timing differences beyond the same lookup. Server HTML only through `RichTextView` (ADR 0009), no `dangerouslySetInnerHTML`
elsewhere. The YouTube iframe is created only on click (CSP allows `youtube-nocookie.com` frames only). No personal data
besides the author's public profile through `MemberDirectory`.

## 6. Frontend

`public` chunk (`features/blog`): `HomePage` (extended), `PostListPage` at `/posts/`, `PostPage` at `/posts/<slug>/` with
`PostBody`, `TableOfContents`, `ReadingMeta`, `RepoTagLink`, `PostList`, `Pager`, slots for `SeriesNav`, `DiscussionPanel`,
`SubscribeForm`; `TrailingSlashRoute` in `app/router.tsx` for those paths; `usePageTitle` per page (post title, "All posts").
The public chunk never imports admin, journal or editor code (`check-bundles.mjs` fails the build). D: `deploy/prod/Caddyfile`
redirect matcher above.

## 7. Result

Slices A (content), C (frontend) and D (deploy) done.

- A content: no migration (CMS-01 built `posts_status_published_idx (status, published_at DESC)`). Domain
  `ReadingTime.minutes` (words by whitespace / 220, rounded half up, at least 1) and `PostContent.displayTitle()`.
  `PostStore.published`, `countPublished` (the list reads `body_text`, not the HTML), `findPublishedBySlug` (one lookup
  `WHERE slug = ? AND status = 'PUBLISHED'`, so a non-published Slug answers exactly as an unknown one).
  `ReadPublicPosts` (`listPublicPosts`, `viewPublicPost`; no permission, `@Transactional(readOnly = true)`), records
  `PostSummary`, `PostSummaryPage`, `PublicPost`, `PublicAuthor {handle, displayName, avatarUrl}`; `coverUrl` from
  `StorageKey.publicUrl()`; `repoUrl` = `<platform.content.trading-repo-url>/tree/<URLEncoder-encoded Repo tag>`
  (`/` becomes `%2F`), the base bound to `TRADING_REPO_URL`. `PublicPostController` under `/api/v1/public/posts` with
  `Cache-Control: public, max-age=60`. Tests: `ReadingTimeTest` (4), `PostContentTest` (+1), `ReadPublicPostsTest` (6:
  statuses, a page of 25 reads posts + count once, Topics once and the directory never, paging bounds, the full view,
  null and deleted Author, each non-published status `404`), `PublicPostsIT` (7: published only newest first without a
  token, the default size and a page past the end, a page of 25 with 25 Authors and their Topics, `400` for `page=-1`,
  `size=0`, `size=101` and a non-number, the full view with `repoUrl`, Author null and deleted, `404` for Draft,
  In review, Scheduled, Unpublished and unknown with one identical body).
- C frontend: `features/blog` `usePublicPosts`, `usePublicPost` (key factory `blogKeys.posts()`), `headings.ts`
  (`parseTimestamp` for `[t=m:ss]` and `[t=h:mm:ss]`, `stripMarker`, `timestampUrl`, `buildToc` with `-2`, `-3` ids),
  components `PostBody` (through `RichTextView`, which gained an optional `renderHeading` hook so headings get their
  ids and the "▶ m:ss" link), `TableOfContents` (two entries or more), `ReadingMeta` (`<time datetime>`, "Updated" when
  later), `RepoTagLink`, `PostList`, `Pager`, the slots `SeriesNav`, `DiscussionPanel` and `useViewPing` (render and do
  nothing yet); pages `HomePage` (five newest, "Read the latest →" to the newest Post, "All posts"), `PostListPage`
  (`/posts/`, 20 a page, `?page=n`), `PostPage` (`/posts/<slug>/`, display title, Topics, Cover, `SubscribeForm` under
  the body, not-found on `404`). Routes `posts` and `posts/:slug` behind `TrailingSlashRoute` in the public group.
  Tests: `headings` (8), `PostBody` (6), `PostPage` (4, slots mocked), `PostListPage`/`HomePage` (3),
  `router.posts` (6: the real route table, `/posts`, `/posts/<slug>`, `/about`, `/subscribe` replaced with the query
  kept, the slash form kept, `/subscribe/confirm` untouched).
- D deploy: `deploy/prod/Caddyfile` answers `301` to `{path}/` for `/posts`, `/posts/<slug>`, `/series/<slug>`,
  `/topics/<slug>`, `/gotchas`, `/about`, `/privacy`, `/terms`, `/subscribe`, `/search`, with the query kept (two
  matchers, with and without a query: Caddy 2.8 has no `{?query}`). `TRADING_REPO_URL` in `compose.prod.yml` (with the
  default) and `.env.example`; `LOCAL_DEVELOPMENT.md` variable table; GLOSSARY "Display title", "Reading time".
- Checks: `./mvnw clean verify -Dmodule=content` (109 unit, 65 integration tests), `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (471), `build` with the bundle check green; `docker compose -f
  deploy/compose.yml --profile app config -q`, the production compose with `.env.example`, `check-env-example.sh`
  (32 variables); `caddy validate` in `caddy:2.8.4-alpine` with a throw-away certificate, and the running image answered
  `301` with the query for every listed path and `200` (the SPA) for `/posts/abc/`, `/subscribe/confirm`, `/forum`,
  `/forum/c/general`, `/posts/abc/def`, `/postsx`.

Deviations:

- The old site's repository was not on this machine (`../edgefromzero.dev` missing): the default of
  `TRADING_REPO_URL` is `https://github.com/nguyenphamkhoi/edgefromzero-trading`, built from the owner's GitHub account
  (the platform's remote) and the trading repository's name in FEATURES JRN-17 and ADR 0024. Change it in `.env` if the
  old site linked elsewhere.
- The list (`PostSummary`) carries no Author, as §2 gives it, so the list reads no Author at all; the Post page reads its
  one Author with one `MemberDirectory.find` call. The "fixed number of queries" for a page of 25 is checked in
  `ReadPublicPostsTest` with counting fakes (posts and count once, Topics once, directory never) and in `PublicPostsIT`
  for the answer; the platform has no SQL statement counter.
- `/posts` (without the slash) also redirects in Caddy and the router: the first criterion asks the other form of every
  old path to redirect.
- `updatedAt` is `updated_content_at` (the last content edit after publishing, CMS-01/02), not the row's `updated_at`,
  which also moves on workflow changes.
- A non-number `page` answers `400 MALFORMED_REQUEST` (the common handler's answer for an unreadable parameter), not
  `VALIDATION_FAILED`.
- "Read the latest" links to the newest Post; "All posts" links to `/posts/`.
- Topics show as plain labels on the list and the Post page; CMS-05 makes them links to `/topics/<slug>/`.
- The timestamp link and a heading's marker are handled on the heading's last text node; a marker inside inline markup
  (`<strong>[t=1:00]</strong>`) is not recognised.
