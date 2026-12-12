# MIG-03 — Old-vs-new URL comparison

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | content, app (+ scripts, deploy) |
| Status | Done |
| Depends on | — |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 4, MIG-03 |

Slices: A content (read facades) · B app (head tags) · D scripts and deploy. Migration prefix `V2026121403` (no
migration). Decisions 14, 15, 27 of the [phase plan](README.md);
[ADR 0034](../../adr/0034-head-tags-for-every-public-page-of-the-old-sitemap.md).

## 1. Goal

The owner proves, URL by URL, that the platform answers every address of the old site with the same page: a script
compares status, title, description, Open Graph tags and canonical of both sites; the platform writes those tags in the
HTML of every public page the old sitemap lists, so they can be compared without a browser.

## 2. API

No JSON endpoint. Head-tag pages of `app.seo.OpenGraphController` (HTML, outside `/api/v1`, `Cache-Control: no-cache`),
in addition to the existing post and thread routes:

| Method | Path | Access | Success | Errors |
|---|---|---|---|---|
| GET, HEAD | `/`, `/posts/`, `/gotchas/`, `/subscribe/`, `/search/`, `/forum` | public | `200` `index.html` with the page's tags | `503` without a template |
| GET, HEAD | `/series/{slug}/`, `/topics/{slug}/` | public | `200` with the tags | `404` unchanged shell for an unknown Slug (a Series with no Published Lesson counts as unknown) |
| GET, HEAD | `/about/`, `/privacy/`, `/terms/` | public | `200` with the Site page's title | — |

Script: `scripts/compare-urls.sh <old-base> <new-base> [--insecure] [--report <file>] [--expected-redirects <file>]
[--site-name <name>]`.

## 3. Rules and acceptance criteria

- [x] `scripts/compare-urls.sh <old-base> <new-base>` reads the old sitemap and RSS, requests every URL on both, and reports per URL: status (200 or one 301 to the expected place), title, meta description, Open Graph title and image, canonical; exits non-zero on any difference; the report is attached to the phase close
- [x] URLs (decision 15): the old `/sitemap-index.xml` and each child sitemap it lists (or `/sitemap.xml` when there is no index), plus every `<item><link>` of the old `/rss.xml`, deduplicated by path; the sitemap and RSS URLs themselves are requested on the new site too (`200`, or one `301` for `/sitemap-index.xml`) (derived)
- [x] Per URL (decision 15): old `200` (else the URL is reported as broken on the old site); new `200`, or exactly one `301` whose target answers `200` and whose fields match, or whose target the `--expected-redirects` file lists (format of MIG-02: `redir <from> <to> 301`); `title` and `og:title` compared after removing a trailing separator (`|`, `·`, `—`, `–`, `-`) and the site name (`--site-name`, default `EdgeFromZero`); `meta name="description"` exact after collapsing whitespace; `og:image` present on both and the new one answers `200` with an `image/*` content type; canonical present on both with a path equal to the page's own path (hosts ignored) (derived)
- [x] Report in Markdown (one table row per URL with each check's result, the differing values beside it, a summary line with counts) to stdout and to `--report`; exit `0` all green, `1` any difference or broken URL, `2` a usage or network error before the comparison; at most 4 requests at once, 20 s timeout, `User-Agent: compare-urls`; `--insecure` accepts a self-signed certificate (the local stack) (derived)
- [x] `scripts/compare-urls/compare-urls.mjs` (Node 22, built-in `fetch`, no dependency) keeps parsing and comparing in pure functions; `node --test scripts/compare-urls/` covers each field rule, the separator rule, one `301` accepted and two refused, an expected redirect, and a whole run against two local fixture servers (green, then one changed title → exit `1`); a CI step runs the tests in the `deploy-files` job (decision 27, derived)
- [x] Head tags (ADR 0034): every route of §2 returns the build's `index.html` with `<title>`, `meta description`, `og:title`, `og:description`, `og:image` (the Cover for a post, else the site default), `og:url`, `og:type`, `twitter:card` and `<link rel="canonical" href="<APP_PUBLIC_URL><canonical path>">`, every value HTML-escaped; the existing post and thread pages gain the canonical link (derived)
- [x] Texts (decision 14): title "<page> · <site.name>" (home: "<site.name>"); descriptions: home `site.description`, `/posts/` "All posts on <site.name>.", a Series its description (else `site.description`), a Topic "Posts about <Topic name>.", `/gotchas/` "Error messages explained, one per post.", Site pages their title, `/subscribe/`, `/search/`, `/forum` short fixed texts; kept as constants in one class so W18's findings change one place (derived)
- [x] Reads through new facade files: `content.facade.SeriesDirectory.findPublished(slug)` (title, description, Published Lesson count) and `content.facade.TopicDirectory.findBySlug(slug)` (name), each one query; the Site page through the content facade's existing public read or a method added to it in a new file (derived)
- [x] Caddy: the `@preview` matcher also sends the page requests of §2 (GET or HEAD, `Accept` naming `text/html`) to the app, marked `# MIG-03`; assets and every other request still take the SPA route (derived)
- [x] Tests: `OpenGraphControllerIT`-style tests per route (tags present and escaped, canonical absolute, `404` for an unknown Series and Topic, a Draft-only Series `404`); facade tests by their own Slugs; the five cases where they apply (no permission case: public pages) (derived)

## 4. Data and events

No table, no event. Reads `content.series`, `series_lessons`, `posts`, `topics`, `site_pages` through the content
module's facade implementations (content's own SQL). Files: `content/facade/SeriesDirectory.java`,
`TopicDirectory.java` and their `Jdbc…` implementations; `app/seo/*`; `deploy/prod/Caddyfile`;
`scripts/compare-urls.sh`, `scripts/compare-urls/`; `.github/workflows/ci.yml` (one step). ARCHITECTURE §6.1 gains the
two facades; §8 and ADR 0034 describe the pages.

## 5. Security

Public, read-only pages; Drafts and Series without a Published Lesson never produce tags (`404`), as the content rules
ask. Values escaped. The script sends no credentials and follows no redirect off the compared host.

## 6. Frontend

— (the SPA's own `usePageTitle` titles stay; the server-written ones match them where the texts are the same).

## 7. Result

Built in one run (slices A, B, D). The real report (old site against beta) is W18.

**Backend.** Content facades (new files, one query each): `SeriesDirectory.findPublished(slug)` →
`PublishedSeries(slug, title, description, publishedLessons)`, empty for an unknown Series or one without a Published
Lesson (`JdbcSeriesDirectory`, inner joins on Published Posts); `TopicDirectory.findBySlug(slug)` → `TopicEntry(slug,
name)` (`JdbcTopicDirectory`); `SitePageDirectory.findTitle(slug)` (`JdbcSitePageDirectory`). App `seo`:
`OpenGraphController` answers `/`, `/posts/`, `/gotchas/`, `/subscribe/`, `/search/`, `/forum`, `/series/{slug}/`,
`/topics/{slug}/`, `/about/`, `/privacy/`, `/terms/` (and the bare form of each slash path, as the post route does);
`PreviewPages` decides (`FixedPage` enum, `seriesPage`, `topicPage`, `sitePage`); `PageTexts` holds every text of
decision 14; `OpenGraphTags` gained the `<title>` text, `og:type` (`article` for posts and threads, `website` for the
other pages), `forPage(...)` and the canonical link on every injected page (an existing canonical in the build is
replaced). No table, event, endpoint in `/api/v1` or OpenAPI change (the controller is `@Hidden`).

**Deploy and script.** The Caddy `@preview` matcher also sends the page requests of §2 to the app (`# MIG-03`); `caddy
validate` green in `caddy:2.8.4-alpine`. `scripts/compare-urls.sh` runs `scripts/compare-urls/compare-urls.mjs` (Node
22, built-in `fetch`, no dependency): discovery, parsing, comparing and the report are exported functions; the client
sends at most 4 requests at once, 20 s timeout, `User-Agent: compare-urls`, never follows a redirect itself (one `301`
on the compared host is decided per URL). Tests in `scripts/compare-urls/test/` (39: every field rule, the separator
rule, the expected-redirects file, the report, the request limit, and whole runs of the shell script against two local
fixture servers: green → `0`, a changed title → `1` naming the URL and field, one `301` accepted, two refused, a
redirect off the host refused, a listed redirect accepted, a broken old page, `/sitemap.xml` without an index,
`--insecure` against a self-signed HTTPS fixture (skipped without `openssl`), exit `2` for an unreachable old site, a
wrong command line and an invalid redirects file). CI: `actions/setup-node` and one step in the `deploy-files` job.

**Tests.** `HeadTagDirectoriesIT` (8, content), `HeadTagPagesIT` (12: every route's tags, escaping, the bare forms,
HEAD, the site-description fallbacks, `404` shell for an unknown, Draft-only or invalid Series and an unknown Topic),
`OpenGraphTagsTest` (+4: canonical replaced once, `forPage` for a list page and the home page, an uncut long
description), `OpenGraphIT` (canonical on posts and threads), `OpenGraphMissingTemplateIT` (`503` on every new route).
No permission case: public pages; no conflict case: read-only pages.

**Checks run.** `./mvnw -B clean verify -Dmodule=content` (277 unit + 206 integration tests, green);
`./mvnw -B clean verify -Dmodule=app` (73 + 61, green); `./mvnw spotless:check` green; `node --test
'scripts/compare-urls/**/*.test.mjs'` 39/39; `caddy validate` green. No frontend change.

**Deviations (decisions taken).**

1. The Site page title is read through a third new facade file, `SitePageDirectory`, not an existing public read
   (the content facade had none for Site pages); ARCHITECTURE §6.1 lists it.
2. `/subscribe/`, `/search/`, `/forum` texts and the Topic title follow the SPA's `usePageTitle` texts ("Subscribe to the
   newsletter", "Search", "Forum", "Topic: <name>"), so the head and the booted SPA agree; descriptions are short fixed
   texts in `PageTexts`, to be matched to the old site after W18.
3. The home page and a Series with an empty description use `site.description`, then `site.tagline`, then the site
   name, so no page has an empty description (the default `site.description` is empty).
4. List pages get `og:type` `website` (posts and threads keep `article`); their description has its white space
   collapsed but is not cut at 160 characters (a Series description may be up to 500).
5. The script accepts one `301` for a child sitemap too (MIG-02 answers `/sitemap-0.xml` with `301 /sitemap.xml`), not
   only for `/sitemap-index.xml`; a sitemap or the feed must also answer an XML content type.
6. The new `og:image` is requested by its path on the compared new base (the tag names `APP_PUBLIC_URL`'s host), so the
   comparison never leaves the given host; a listed expected redirect still has to reach a `200` target, and its field
   checks are reported as skipped.
7. A line of the expected-redirects file that is not a blank line, a comment or `redir <from> <to> 301` (or
   `permanent`) is a usage error (exit `2`), so a typo cannot hide a redirect.
8. Node 22's `node --test` does not take a directory: the CI step and the docs run
   `node --test 'scripts/compare-urls/**/*.test.mjs'`.

**Follow-ups.** W18 (the real comparison) adjusts `PageTexts` and fills MIG-02's redirect file; MIG-02 runs the
comparison with `--expected-redirects deploy/prod/old-site-redirects.caddy` (hand-over).
