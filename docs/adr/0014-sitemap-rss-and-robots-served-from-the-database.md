# 0014. sitemap.xml, RSS and robots.txt are served by the app from the database

- Status: Accepted
- Date: 2026-12-06
- Feature: CMS-10, CMS-11

## Context

The static blog builds `/rss.xml` (`@astrojs/rss`), `/sitemap-index.xml` (`@astrojs/sitemap`) and a static `robots.txt` at
deploy time. In the platform, posts change in the database, so these files must come from it. Feed readers already follow
`/rss.xml`; the URL must not change.

## Decision

- `GET /rss.xml` (content module): RSS 2.0 of the 30 latest published posts (title, link, guid = the post URL, pubDate,
  description = the excerpt), written with the JDK's XML stream writer; `Cache-Control: public, max-age=600`.
- `GET /sitemap.xml` (app, from the content and forum facades): the home page, `/posts/`, every published post, series and
  topic, `/gotchas/`, `/forum` and every visible forum category and thread, with `lastmod`. `GET /sitemap-index.xml`
  answers 301 to `/sitemap.xml`, so the URL the old site submitted keeps working.
- `GET /robots.txt` (app): allows everything except `/api/`, `/admin`, `/journal`, `/account` and `/preview` (Phase 2
  decision 56), and names the sitemap; disallows everything while `SITE_BETA=true`.
- Drafts, scheduled posts and hidden threads never appear (CODING_RULES → Content rules).

## Consequences

- No build step for these files; a published post is in the feed within the cache time.
- The Phase 4 URL comparison checks these three URLs like the pages.
