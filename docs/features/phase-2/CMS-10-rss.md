# CMS-10 — RSS

| | |
|---|---|
| Phase | 2 — Community |
| Module | content |
| Status | Planned |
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

- [ ] ADR 0014: `/rss.xml` with the 30 latest published posts; valid RSS 2.0 (test against the schema's required elements)
- [ ] The document is `<rss version="2.0">` with one `<channel>` holding the required `title`, `link`, `description`, plus `language` (`en`), `lastBuildDate` (the newest item's date) and `<atom:link rel="self" type="application/rss+xml">` (derived)
- [ ] Each `<item>` has `title` (the display title: the Error text for a gotcha, the title otherwise, as the old feed did), `link` and `guid` (`isPermaLink="true"`) both the absolute `<platform.public-url>/posts/<slug>/`, `pubDate` (RFC 822, from `published_at`), `description` (the excerpt) and one `<category>` per Topic name (derived, ADR 0014)
- [ ] Only `status = 'PUBLISHED'` posts, newest `published_at` first, at most 30; a Draft, Scheduled, In review or Unpublished post is never in the feed, and an unpublished post leaves it within the cache time (derived, content rules)
- [ ] (hand-over from ADM-05) the channel title and description come from `admin.facade.SiteSettings` (`site.name`, `site.description`); with no value the defaults of `SiteSettingKeys` ("EdgeFromZero") are used; a test changes the name and reads it in the feed
- [ ] Written with the JDK `XMLStreamWriter` (no library): text is escaped by the writer, characters illegal in XML 1.0 are removed first, so a title with `&`, `<` or a control character still gives a well-formed document (derived)
- [ ] An empty blog gives a valid channel with no items (derived)
- [ ] Tests: unit test of the XML builder (required elements, escaping, RFC 822 date, absolute links); integration test with 31 published posts, a Draft and an unpublished post (30 items, order, none of the excluded), parsed with a namespace-aware XML parser, headers (`Content-Type`, `Cache-Control`), empty feed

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
