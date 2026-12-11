# 0013. A React SPA for every page, served statically; Open Graph tags injected into index.html for shared URLs

- Status: Accepted
- Date: 2026-12-06
- Feature: OPS-12, OPS-03

## Context

The owner chose a React SPA for every page and no SEO work. Links to posts and forum threads are still shared on social
networks and chat apps, whose crawlers do not run JavaScript: without server-side tags, every preview would show the same
generic title. A guest reading a post should not download the admin or journal code.

| Option | Why not chosen |
|---|---|
| Server-side rendering or prerendering | Excluded by the owner; a Node runtime on the VPS |
| Static pages per post generated at publish time | A second rendering path to keep in step with the SPA |

## Decision

1. Caddy serves `frontend/dist` for every path, with `index.html` as the fallback.
2. **Open Graph injection:** Caddy sends `GET /posts/{slug}/` and `GET /forum/t/{number}/{slug}` (HTML requests) to the
   app (amended 2026-12-11, Phase 2 plan decision 16: the trailing-slash post path is canonical; Caddy first answers `301`
   from the bare `/posts/{slug}` form). `app.seo.OpenGraphController` reads the post through `content.facade.PostDirectory` or the thread through
   `forum.facade.ThreadDirectory`, and returns `index.html` with `<title>`, `<meta name="description">`, `og:title`,
   `og:description`, `og:image` (the cover, or the site default), `og:url`, `og:type`, `twitter:card` replaced, every value
   HTML-escaped. A draft or unknown slug returns `index.html` unchanged with status 404; a slug in the redirect table
   returns 301 to the new URL. The template is the `index.html` of the same build, baked into the app image
   (`OG_INDEX_HTML_PATH`).
3. **Per-page title:** a `usePageTitle` hook sets `document.title` on every route.
4. **Bundle splitting:** route groups are lazy chunks (`public`, `auth`, `account`, `forum-write`, `journal`, `admin`).
   `scripts/check-bundles.mjs` runs after `vite build` and fails when the entry or the `public` chunk reaches
   `features/admin`, `features/journal` or a TipTap package.
5. While `SITE_BETA=true`, Caddy adds `X-Robots-Tag: noindex` and `robots.txt` disallows everything.

## Consequences

- One rendering path (React); share previews work for the two URL kinds that are shared.
- Search engines that run JavaScript can still index the site after the cut-over; no other SEO work is planned.
- The OG controller depends on the build's `index.html`: CI builds the frontend before the app image.
