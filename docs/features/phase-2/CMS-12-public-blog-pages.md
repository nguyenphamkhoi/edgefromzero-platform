# CMS-12 — Public blog pages

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend, deploy) |
| Status | Planned |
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

- [ ] `/`, `/posts/`, `/posts/<slug>/`, `/series/<slug>/`, `/topics/<slug>/`, `/gotchas/`, `/about/`, `/subscribe/`, `/search/` exactly as the old site's URLs (trailing slash canonical, the other form redirects); post page: reading time, table of contents from h2/h3, YouTube lite (iframe on click only), copy button on code blocks, callouts, `[t=m:ss]` timestamp links, repo tag link, series navigation, published and updated dates
- [ ] Built here: `/`, `/posts/`, `/posts/<slug>/` and the redirect rule for every path of the criterion (plus `/privacy/` and `/terms/`); `/series/` (CMS-04), `/topics/` and `/gotchas/` (CMS-05), `/about/` (CMS-18), `/subscribe/` (NTF-06), `/search/` (CMS-09) and the series navigation (CMS-04) arrive with their features (derived)
- [ ] Only `status = 'PUBLISHED'` posts are in either answer; a Draft, In review, Scheduled or Unpublished slug answers `404` and a published slug answers `200` (derived, content rules)
- [ ] Reading time is `max(1, round(words / 220))` from `body_text`, computed once in the domain and returned as `readingMinutes` (derived, plan §2)
- [ ] Authors of one page are read with one `MemberDirectory.find(Set<UUID>)` call; a null `author_id` shows the site (derived, B4)
- [ ] `repoUrl` is `<platform.content.trading-repo-url>/tree/<url-encoded repoRef>`, null without `repoRef`; the base is configuration (`TRADING_REPO_URL`, default the old site's repository), documented in `.env.example` and `LOCAL_DEVELOPMENT.md` (derived)
- [ ] The table of contents lists h2 and h3 of the body, built in the browser with unique heading ids (`-2` suffix on a clash); shown when there are two or more entries; a heading's `[t=m:ss]` marker is removed from its text and from the table (derived)
- [ ] `[t=m:ss]` (also `[t=h:mm:ss]`) at the end of a heading becomes a "▶ m:ss" link to `https://www.youtube.com/watch?v=<youtubeId>&t=<s>s`; without a `youtubeId` the marker is removed and no link is drawn; parsing is one pure function with unit tests (derived, old blog's `parseTimestamp`)
- [ ] The body renders only through `RichTextView`; a `div[data-youtube-id]` placeholder renders `YouTubeLite` (thumbnail from `i.ytimg.com`, no `youtube-nocookie.com` request before the click); code blocks render `CodeBlock` with the copy button; callouts render with the style the POST sanitizer policy allows (derived, CODING_RULES)
- [ ] Published date and, when `updatedAt` is later, an "Updated" date are shown with `<time datetime>`; the `/posts/` page pages with `Pager`; the home page shows the five newest posts and a "Read the latest" link (derived)
- [ ] Router: each of these paths without its trailing slash redirects client-side (`replace`) to the slash form; Caddy answers `301` with the query string kept for `/posts/<slug>`, `/series/<slug>`, `/topics/<slug>`, `/gotchas`, `/about`, `/privacy`, `/terms`, `/subscribe`, `/search`; `/subscribe/confirm`, `/forum/**` and every other path are untouched (derived, decision 16)
- [ ] (hand-over from NTF-06) `SubscribeForm` appears under every post; (to CMS-04, CMS-08, CMS-13) the post page has named slots `series`, `discussion` and a `useViewPing` call site that render nothing until those features fill them
- [ ] Tests: domain `ReadingTime`; integration tests for both endpoints (published, each non-published status `404`, paging bounds `400`, author null, page of 25 uses a fixed number of queries); Vitest for `parseTimestamp`, table of contents ids, `PostBody` (YouTube placeholder, callout, no-`youtubeId` marker), `PostPage` slots and trailing-slash redirects; the Caddyfile checked with `caddy validate` in the proxy image (run by hand, noted in Result)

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
