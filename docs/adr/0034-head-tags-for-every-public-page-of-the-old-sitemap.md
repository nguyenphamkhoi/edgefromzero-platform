# 0034. Server-written head tags for every public page of the old sitemap, with a canonical link

- Status: Accepted
- Date: 2026-12-12
- Feature: MIG-03

## Context

[ADR 0013](0013-spa-without-ssr-with-open-graph-injection.md) has the app write the `<title>`, description and Open Graph
tags into `index.html` for two kinds of URL only: posts and forum threads. Every other page gets the generic shell, and
the SPA sets its title in the browser. Phase 4's URL comparison (MIG-03) must show that each old URL answers with the
same title, description, Open Graph tags and canonical, over plain HTTP (no browser runs on the build machine, and the
comparison should run anywhere with Node). The old site's sitemap lists the home page, the post list, Series, Topics,
the Gotchas list and the site pages besides the posts. No injected page carries a canonical link today.

| Option | Why not chosen |
|---|---|
| Compare in a headless browser | Playwright browsers are not on the build machine; slow over hundreds of URLs; the HTML crawlers see would still be generic |
| Server-side rendering | Excluded by ADR 0013 |

## Decision

1. The Open Graph route also answers HTML requests for `/`, `/posts/`, `/series/<slug>/`, `/topics/<slug>/`,
   `/gotchas/`, `/about/`, `/privacy/`, `/terms/`, `/subscribe/`, `/search/` and `/forum` (Caddy's matcher widened the
   same way as for posts): `index.html` with the page's title, description and Open Graph tags; an unknown Series or
   Topic (or a Series without a Published Lesson) answers `404` with the unchanged shell.
2. Every injected page, posts and threads included, gets `<link rel="canonical" href="<APP_PUBLIC_URL><canonical path>">`.
3. The texts of list pages are constants in one class, matched to the old site's after the first real comparison.
4. Reads go through content facades (`SeriesDirectory`, `TopicDirectory`), one query per page.

## Consequences

- The comparison can check titles, descriptions, Open Graph tags and canonical with `fetch`; share previews of list
  pages show their own title.
- Unknown Series and Topic URLs answer a real `404`; other unknown paths still get the SPA's `200` shell.
- Two more facades in content; the app's `seo` package grows by one route table.
