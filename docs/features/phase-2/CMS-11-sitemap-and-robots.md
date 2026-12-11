# CMS-11 — Sitemap and robots

| | |
|---|---|
| Phase | 2 — Community |
| Module | app (+ content and forum facades) |
| Status | Done |
| Depends on | CMS-04, CMS-05, FRM-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-11 |

Slices: A app · B content (`ContentSitemap`) · B forum (`ForumSitemap`) · D deploy

## 1. Goal

Search engines find every public page: the app serves `/sitemap.xml` built from the database, `/sitemap-index.xml` keeps the
old site's submitted URL alive, and `/robots.txt` keeps crawlers out of a beta site.

## 2. API

Outside `/api/v1` (not in the OpenAPI document); `SecurityConfig` already opens non-`/api` paths.

| Method | Path | Access | Success | Errors |
|---|---|---|---|---|
| GET | `/sitemap.xml` (`viewSitemap`) | public | `200 application/xml; charset=UTF-8`, `Cache-Control: public, max-age=600` | generic `500` problem only |
| GET | `/sitemap-index.xml` (`viewSitemapIndexRedirect`) | public | `301`, `Location: <platform.public-url>/sitemap.xml` | — |
| GET | `/robots.txt` (`viewRobots`) | public | `200 text/plain; charset=UTF-8`, `Cache-Control: public, max-age=600` | — |

## 3. Rules and acceptance criteria

- [x] ADR 0014: `/sitemap.xml`, `/sitemap-index.xml` → 301, `/robots.txt`, beta disallow
- [x] `sitemap.xml` is a `urlset` in the sitemaps.org 0.9 namespace; every `<loc>` is absolute (`platform.public-url`) and XML-escaped, every entry has `<lastmod>` (derived)
- [x] It lists: `/`, `/posts/`, `/gotchas/`, `/about/`, `/privacy/`, `/terms/`, `/subscribe/`, `/forum`; every published post `/posts/<slug>/`; every Series `/series/<slug>/`; every Topic with a published post `/topics/<slug>/`; every forum category `/forum/c/<slug>`; every visible thread `/forum/t/<number>/<slug>` (old-blog paths keep the trailing slash, forum paths have none, plan decision 16); not `/search/`, `/api`, `/admin`, account or journal pages (derived)
- [x] `lastmod`: a post's `updated_content_at` (else `published_at`); a Series or Topic the newest of its published posts; a category and the home page the newest of their content; a thread its `last_reply_at` (else creation); a site page its `updated_at` (derived)
- [x] Never listed: Draft, In review, Scheduled and Unpublished posts, a Topic with no published post (its page answers `404`), hidden, pending-approval and deleted threads; a Series is listed from its creation because its page answers `200` even when empty (derived, content rules)
- [x] The file holds at most 50 000 URLs: the fixed pages, posts, Series, Topics and categories come first, then threads by newest activity until the cap (`platform.seo.sitemap-max-urls`, default 50000; a test sets 10); the facades return pages of 1 000 so the writer streams (derived, sitemaps.org limit)
- [x] `robots.txt` outside beta: `User-agent: *`, `Allow: /`, `Disallow: /api/`, `/admin`, `/journal`, `/account`, `/preview` (plan decision 56), and `Sitemap: <public-url>/sitemap.xml`; with `SITE_BETA=true`: `User-agent: *` and `Disallow: /` only (ADR 0014) (derived)
- [x] (hand-over from ADM-05) the beta flag is `platform.site.beta`, which ADM-05 (wave 1) binds to `SITE_BETA` (default `true`, the safe side, plan decision 43); robots reads it and defines nothing new; a test runs with the property on and off
- [x] `/sitemap-index.xml` answers `301` in every case, even with an empty database (derived)
- [x] (hand-over from CMS-04, CMS-05) Series and Topic slugs reach the sitemap through `content.facade.ContentSitemap`; (hand-over from FRM-03) threads and categories through `forum.facade.ForumSitemap`
- [x] Tests: unit test of the writer (escaping, namespace, cap); integration tests seeding one of every state (only the published and visible ones appear), robots with the flag on and off, the `301`, `lastmod` of an edited post; a boundary test shows `app.seo` calls facades only

## 4. Data and events

No table, no migration (prefix `V2026121213` unused), no event. New facade interfaces (reads only, batched by keyset, each
entry a record `SitemapEntry(path, lastModified)`): `content.facade.ContentSitemap` (posts, Series, Topics, site pages) and
`forum.facade.ForumSitemap` (categories, visible threads). Code in `com.edgefromzero.app.seo` (`SitemapController`,
`RobotsController`, `SitemapWriter`), next to OPS-12's `OpenGraphController`. Configuration `platform.seo.sitemap-max-urls`,
documented in `docs/LOCAL_DEVELOPMENT.md`; reads ADM-05's `platform.site.beta` (no new environment variable).

## 5. Security

Public and read-only; published and visible content only. Nothing personal or private is listed (no member pages, no
journal). Facade methods never write. Caddy's beta `X-Robots-Tag: noindex` stays as the second guard.

## 6. Frontend

— D: Caddy: add `handle /sitemap-index.xml` to the app (`/sitemap.xml`, `/robots.txt` and `/rss.xml` already exist from OPS-07);
Vite: proxy `/sitemap.xml`, `/sitemap-index.xml` and `/robots.txt` to the backend for the dev server and preview.

## 7. Result

Slices B (content, forum), A (app) and D (deploy) done. No migration (`V2026121213` unused), no event, no new
environment variable.

- B: `common.sitemap.SitemapEntry(path, lastModified)` and `SitemapPage(entries, next)` (keyset page, at most
  `MAX_SIZE` 1 000, `checkLimit`, a short page has no `next`), shared by both facades as `common.search` is.
  `content.facade.ContentSitemap` (`JdbcContentSitemap`): `newestPostChange`, `newestGotchaChange` (Published only,
  `COALESCE(updated_content_at, published_at)`), `sitePages` (`/about/`, `/privacy/`, `/terms/` with `updated_at`),
  `posts`, `series` (every Series: newest change of its Published Lessons, else `created_at`) and `topics` (Topics with
  a Published Post: their newest change), paged by slug. `forum.facade.ForumSitemap` (`JdbcForumSitemap`):
  `newestActivity`, `categories` (by slug: newest visible activity, else `updated_at`) and `threads` (visible, not
  deleted, `last_reply_at DESC, number DESC` on `threads_activity_idx`, cursor `<instant>/<number>`).
- A: `app.seo.SitemapWriter` (JDK `XMLStreamWriter`, `urlset` in the sitemaps.org 0.9 namespace, absolute escaped
  `<loc>` from `platform.public-url`, `<lastmod>` ISO instant in whole seconds; fixed pages, posts, Series, Topics,
  Categories, then Threads; asks each facade for at most the URLs still free, so the cap
  `platform.seo.sitemap-max-urls` (default 50 000, refused outside 1–50 000) stops the reads too). `SitemapController`
  (`viewSitemap`: `application/xml;charset=UTF-8`, `Cache-Control: public, max-age=600`; `viewSitemapIndexRedirect`:
  `301` to `<public-url>/sitemap.xml`, reads nothing) and `RobotsController` (`viewRobots`, text fixed at start-up from
  `admin.facade.SiteProperties.beta`), both `@Hidden`; HEAD through Spring MVC.
- D: Caddy `handle /sitemap-index.xml` (checked with `caddy adapt`); Vite proxies `/sitemap.xml`,
  `/sitemap-index.xml` and `/robots.txt`. Docs: ARCHITECTURE facade rows, ADR 0014 (`/preview`), LOCAL_DEVELOPMENT
  (property, Vite proxy row).
- Tests: `SitemapWriterTest` (8: order, namespace, lastmod and its fallback, escaping, cap 10 with no Thread read, cap
  inside the Threads, pages of 1 000, empty facades, cap out of range), `RobotsControllerTest` (flag on and off),
  `SeoBoundaryTest` (`app.seo` depends on modules only through their facades and on no JDBC), `SitemapIT` (6: Posts of
  every state, the `lastmod` of an edited Post, Series with and without Lessons, Topics with only drafts left out,
  visible / hidden / pending / deleted Threads and their Category's `lastmod`, HEAD, the `301`, robots of the beta test
  context), `ContentSitemapIT` (4), `ForumSitemapIT` (3: equal activities across pages, Category lastmod, bad cursor).

Deviations:

- Fixed pages with nothing behind them (`/subscribe/`, and `/`, `/posts/`, `/gotchas/`, `/forum` while empty) take the
  instance's start time as `lastmod`, so every entry has one. The home page uses the newest Post change.
- The writer reads the facades page by page but the controller buffers the document (about 7 MB at the cap), so a
  failure is still the generic `500` problem and not a cut-off file.
- `SitemapEntry` and `SitemapPage` live in `common.sitemap` (no logic beyond the limit check), not in each facade.
- Robots with the flag off is tested on the controller with a standalone MockMvc; the integration test covers the flag
  on (the test context's default), so no second Spring context is cached for it.

