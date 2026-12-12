# MIG-03 — Old-vs-new URL comparison

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | content, app (+ scripts, deploy) |
| Status | Planned |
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

- [ ] `scripts/compare-urls.sh <old-base> <new-base>` reads the old sitemap and RSS, requests every URL on both, and reports per URL: status (200 or one 301 to the expected place), title, meta description, Open Graph title and image, canonical; exits non-zero on any difference; the report is attached to the phase close
- [ ] URLs (decision 15): the old `/sitemap-index.xml` and each child sitemap it lists (or `/sitemap.xml` when there is no index), plus every `<item><link>` of the old `/rss.xml`, deduplicated by path; the sitemap and RSS URLs themselves are requested on the new site too (`200`, or one `301` for `/sitemap-index.xml`) (derived)
- [ ] Per URL (decision 15): old `200` (else the URL is reported as broken on the old site); new `200`, or exactly one `301` whose target answers `200` and whose fields match, or whose target the `--expected-redirects` file lists (format of MIG-02: `redir <from> <to> 301`); `title` and `og:title` compared after removing a trailing separator (`|`, `·`, `—`, `–`, `-`) and the site name (`--site-name`, default `EdgeFromZero`); `meta name="description"` exact after collapsing whitespace; `og:image` present on both and the new one answers `200` with an `image/*` content type; canonical present on both with a path equal to the page's own path (hosts ignored) (derived)
- [ ] Report in Markdown (one table row per URL with each check's result, the differing values beside it, a summary line with counts) to stdout and to `--report`; exit `0` all green, `1` any difference or broken URL, `2` a usage or network error before the comparison; at most 4 requests at once, 20 s timeout, `User-Agent: compare-urls`; `--insecure` accepts a self-signed certificate (the local stack) (derived)
- [ ] `scripts/compare-urls/compare-urls.mjs` (Node 22, built-in `fetch`, no dependency) keeps parsing and comparing in pure functions; `node --test scripts/compare-urls/` covers each field rule, the separator rule, one `301` accepted and two refused, an expected redirect, and a whole run against two local fixture servers (green, then one changed title → exit `1`); a CI step runs the tests in the `deploy-files` job (decision 27, derived)
- [ ] Head tags (ADR 0034): every route of §2 returns the build's `index.html` with `<title>`, `meta description`, `og:title`, `og:description`, `og:image` (the Cover for a post, else the site default), `og:url`, `og:type`, `twitter:card` and `<link rel="canonical" href="<APP_PUBLIC_URL><canonical path>">`, every value HTML-escaped; the existing post and thread pages gain the canonical link (derived)
- [ ] Texts (decision 14): title "<page> · <site.name>" (home: "<site.name>"); descriptions: home `site.description`, `/posts/` "All posts on <site.name>.", a Series its description (else `site.description`), a Topic "Posts about <Topic name>.", `/gotchas/` "Error messages explained, one per post.", Site pages their title, `/subscribe/`, `/search/`, `/forum` short fixed texts; kept as constants in one class so W18's findings change one place (derived)
- [ ] Reads through new facade files: `content.facade.SeriesDirectory.findPublished(slug)` (title, description, Published Lesson count) and `content.facade.TopicDirectory.findBySlug(slug)` (name), each one query; the Site page through the content facade's existing public read or a method added to it in a new file (derived)
- [ ] Caddy: the `@preview` matcher also sends the page requests of §2 (GET or HEAD, `Accept` naming `text/html`) to the app, marked `# MIG-03`; assets and every other request still take the SPA route (derived)
- [ ] Tests: `OpenGraphControllerIT`-style tests per route (tags present and escaped, canonical absolute, `404` for an unknown Series and Topic, a Draft-only Series `404`); facade tests by their own Slugs; the five cases where they apply (no permission case: public pages) (derived)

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

Filled when built. The real report (old site against beta) is W18.
