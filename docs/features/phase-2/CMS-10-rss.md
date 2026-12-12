# CMS-10 — RSS

| | |
|---|---|
| Phase | 2 — Community |
| Module | content |
| Status | Done |
| Depends on | CMS-02 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-10 |

Slices: A content · D deploy

## 1. Goal

Feed readers that follow `/rss.xml` on the old site keep working: the platform serves the same URL from the database with the
30 latest published posts.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET (and HEAD) | `/rss.xml` (`viewRssFeed`) | public (not under `/api`; `SecurityConfig` already opens it) | — | `200 application/rss+xml; charset=UTF-8`, `Cache-Control: public, max-age=600` | none from the application; a database failure is the generic `500` problem |

The path is outside `/api/v1`, so it is not in the OpenAPI document. Caddy already proxies `/rss.xml` to the app (OPS-07).

## 3. Rules and acceptance criteria

- [x] ADR 0014: `/rss.xml` with the 30 latest published posts; valid RSS 2.0 (test against the schema's required elements)
- [x] The document is `<rss version="2.0">` with one `<channel>` holding the required `title`, `link`, `description`, plus `language` (`en`), `lastBuildDate` (the newest item's date) and `<atom:link rel="self" type="application/rss+xml">` (derived)
- [x] Each `<item>` has `title` (the display title: the Error text for a gotcha, the title otherwise, as the old feed did), `link` and `guid` (`isPermaLink="true"`) both the absolute `<platform.public-url>/posts/<slug>/`, `pubDate` (RFC 822, from `published_at`), `description` (the excerpt) and one `<category>` per Topic name (derived, ADR 0014)
- [x] Only `status = 'PUBLISHED'` posts, newest `published_at` first, at most 30; a Draft, Scheduled, In review or Unpublished post is never in the feed, and an unpublished post leaves it within the cache time (derived, content rules)
- [x] (hand-over from ADM-05) the channel title and description come from `admin.facade.SiteSettings` (`site.name`, `site.description`); with no value the defaults of `SiteSettingKeys` ("EdgeFromZero") are used; a test changes the name and reads it in the feed
- [x] Written with the JDK `XMLStreamWriter` (no library): text is escaped by the writer, characters illegal in XML 1.0 are removed first, so a title with `&`, `<` or a control character still gives a well-formed document (derived)
- [x] An empty blog gives a valid channel with no items (derived)
- [x] Tests: unit test of the XML builder (required elements, escaping, RFC 822 date, absolute links); integration test with 31 published posts, a Draft and an unpublished post (30 items, order, none of the excluded), parsed with a namespace-aware XML parser, headers (`Content-Type`, `Cache-Control`), empty feed

## 4. Data and events

Schema `content`: reads `posts`, `post_topics`, `topics` (one query for the items, one for their Topics; no per-row query).
No migration (prefix `V2026121122` unused; wave 5, plan decision 39); the existing index (`status`, `published_at DESC`) serves the query. No event.

## 5. Security

Anonymous, read-only, published data only. The feed holds no personal data (no author names). The cache header is the only
control on freshness; no setting.

## 6. Frontend

— (the feed is not a page). D: `frontend/vite.config.ts` proxies `/rss.xml` to the backend (like `/api`) for the dev server and
the preview; the Caddy route exists already (OPS-07).

## 7. Result

Slices A (content) and D (deploy) done; no migration, no event, no job, no new error code.

- A content: package `content.feed`. `feed.domain.RssDocument.write(Channel, List<Item>)` writes the UTF-8 document with
  `XMLOutputFactory.newDefaultFactory()` (the JDK's writer, whatever else is on the class path): `<rss version="2.0"
  xmlns:atom="http://www.w3.org/2005/Atom">`, one `<channel>` with `title`, `link` (`<platform.public-url>/`),
  `description`, `language` `en`, `lastBuildDate` (the newest item's `published_at`), `<atom:link href="…/rss.xml"
  rel="self" type="application/rss+xml"/>`; each `<item>` with `title` (the display title), `link` and
  `guid isPermaLink="true"` (`<platform.public-url>/posts/<slug>/`), `pubDate`, `description` (the excerpt) and one
  `category` per Topic name (sorted by name). Dates are RFC 822 in GMT (`Tue, 01 Dec 2026 09:05:07 GMT`); every text
  loses the characters XML 1.0 forbids before the writer escapes it. `feed.application.ReadRssFeed.viewRssFeed()`
  (`@Transactional(readOnly = true)`) reuses `PostStore.published(0, 30)` (`status = 'PUBLISHED'`, newest
  `published_at` first, served by `posts_status_published_idx`) and `TopicStore.topicsOf` (one query, skipped for an
  empty blog), the channel from `admin.facade.SiteSettings` (`SITE_NAME`, `SITE_DESCRIPTION`). `feed.api.RssFeedController`
  `GET /rss.xml` (`viewRssFeed`; HEAD through Spring MVC) answers `application/rss+xml;charset=UTF-8` and
  `Cache-Control: public, max-age=600`; `@Hidden`, so the OpenAPI document and `api.ts` do not change (`gen-api.sh`
  run, no diff). `SecurityConfig` unchanged (`/rss.xml` already falls under `anyRequest().permitAll()`).
- D deploy: `frontend/vite.config.ts` proxies `/rss.xml` to the backend for the dev server and the preview;
  LOCAL_DEVELOPMENT's port table names it.
- Tests: `RssDocumentTest` (every required element, `atom:link`, `guid`, RFC 822 dates, absolute links, `&`, `<`, `>`,
  quotes, control characters, a lone surrogate and U+FFFE/U+FFFF removed while an emoji stays, empty channel, UTF-8
  declaration; parsed namespace-aware), `ReadRssFeedTest` (only Published, newest first, 31 → newest 30, the Gotcha's
  Error text as title, Topics read once and not at all for an empty blog, the site settings as title and description),
  `RssFeedIT` (31 Published Posts, a Draft and an Unpublished Post newer than all: exactly the 30 newest Published in
  order, item and channel elements, headers on GET and HEAD without a token; a Published Post set to Unpublished leaves
  the feed; `site.name` and `site.description` changed through `SiteSettingRows` and read in the feed; the empty blog
  read inside a rolled-back change that unpublishes every Post, since the database is shared). Line coverage of
  `content.feed`: domain 54/56, application 25/25, api 8/8.
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=content` (139 unit, 91
  integration tests, green), `spotless:check` green, `sh scripts/gen-api.sh` (no change); frontend `format:check`,
  `lint`, `typecheck`, `test` (510), `build` with the bundle check green.
- Deviations: (1) a blank `site.description` (its default is empty) falls back to the site name, so the required
  `description` has text; (2) an empty blog leaves out `lastBuildDate` (optional in RSS 2.0; there is no newest item);
  (3) the empty-feed integration test unpublishes every Post inside a transaction it rolls back, because the shared test
  database holds other classes' Posts; (4) MockMvc keeps a HEAD answer's body (the servlet container drops it), so the
  HEAD test checks status and headers only.
