# OPS-12 — Open Graph injection

| | |
|---|---|
| Phase | 2 — Community |
| Module | app (+ deploy) |
| Status | Planned |
| Depends on | CMS-06, FRM-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, OPS-12 |

Slices: A app · D deploy

## 1. Goal

A link to a post or a forum thread shared on a social network or chat app shows its own title, description and image: for these
two URL kinds the server returns the SPA's `index.html` with the preview tags filled in.

## 2. API

Outside `/api/v1` (not in the OpenAPI document); Caddy sends only `GET`/`HEAD` requests whose `Accept` header contains
`text/html` for these paths to the app, everything else is served as static files.

| Method | Path | Access | Success | Errors |
|---|---|---|---|---|
| GET, HEAD | `/posts/{slug}/` (`renderPostPreviewPage`) | public | `200 text/html` (`index.html` with the tags below), `Cache-Control: no-cache` | `404` with `index.html` unchanged (unknown or not published); `301` to `/posts/<new>/` for a slug in the redirect table |
| GET, HEAD | `/forum/t/{number}/{slug}` (`renderThreadPreviewPage`) | public | `200 text/html` as above | `404` with `index.html` unchanged (unknown number, hidden, pending or deleted thread, non-numeric number); `301` to `/forum/t/<number>/<canonical slug>` when the slug differs |

Errors here are HTML (the SPA shell renders its own not-found page), not RFC 7807 problems; there is no `code`.

## 3. Rules and acceptance criteria

- [ ] ADR 0013: `/posts/<slug>/` and `/forum/t/<n>/<slug>` HTML requests return `index.html` with escaped title, description, image, URL, type; unknown or draft → 404 with the plain shell; redirect-table slug → 301; tested with a crawler user agent and a script-injection title
- [ ] The canonical post route is the trailing-slash form (CMS-12, decision 16); the app maps `/posts/{slug}/` and also answers `/posts/{slug}` the same way, as a fallback when a request reaches it without Caddy's `301` of the bare form (ADR 0013 and FEATURES amended to the slash form) (derived)
- [ ] Tags written: `<title>` (`<title> · <site name>`), `<meta name="description">`, `og:title`, `og:description`, `og:image` (with `og:image:alt` for a cover), `og:url`, `og:type` (`article`), `og:site_name`, `twitter:card` (`summary_large_image`); the build's `<title>` and description meta are replaced and the other tags inserted before `</head>`; the rest of the file is byte-identical, so the SPA boots as usual (derived)
- [ ] Post: title is the display title (Error text for a gotcha), description the excerpt, image the cover as an absolute `<platform.public-url>/media/…` URL (a `public/content/…` key maps to `/media/content/…`) or `<public-url>/og-default.png`, `og:url` the canonical post URL (derived)
- [ ] Thread: title the thread title, description the `excerpt` of `ThreadDirectory.byNumber` (FRM-03: the first post's plain text) collapsed to one line and cut at 160 characters with `…`, image the default, `og:url` the canonical thread URL; no author, no personal data (derived)
- [ ] Every inserted value is HTML-escaped for text and attributes (`& < > " '`); a post titled `<script>alert(1)</script>` appears as `&lt;script&gt;…` and the response holds no `<script>alert` (derived, tested)
- [ ] Order of decisions for a post path: published post → `200`; else `PostDirectory.resolveRedirect(path)` → `301`; else `404`. A Draft, Scheduled, In review or Unpublished slug is indistinguishable from an unknown one (derived)
- [ ] Thread: lookup by number through `ThreadDirectory`; a visible thread with another slug in the URL gets `301` to the canonical slug, query string dropped (derived)
- [ ] `index.html` is read once from `platform.seo.index-html-path` (`OG_INDEX_HTML_PATH`); when the file is missing the app still starts, logs one warning, and these routes answer `503` (derived, so local runs and tests without a build work)
- [ ] `frontend/public/og-default.png` is the old site's `public/og-default.png` (the owner's own asset), served by Caddy at `/og-default.png` (plan decision 35)
- [ ] (hand-over from CMS-06) `content.facade.PostDirectory.resolveRedirect(path)` returns the new path of an old slug, or empty
- [ ] (hand-over from CMS-02, FRM-03) `PostDirectory.findPublishedBySlug` gives the display-title parts, excerpt and cover of plan decision 40, `ThreadDirectory.byNumber` the thread's title, slug and excerpt; neither record is changed here
- [ ] Tests: unit test of the tag writer (escaping of every value, missing optional parts, collapse and cut); integration tests with a fixture copy of the real `frontend/index.html` and the header `User-Agent: facebookexternalhit/1.1`: published post, cover and no cover, script-injection title, draft slug `404`, old slug `301`, thread `200`, wrong thread slug `301`, hidden thread `404`, missing template `503`; a check that Caddy's matcher text parses (`caddy validate`, noted in Result)

## 4. Data and events

No table, no migration (prefix `V2026121202` unused), no event. Code in `com.edgefromzero.app.seo` (`OpenGraphController`,
`OpenGraphTags`, `IndexHtmlTemplate`), using `content.facade.PostDirectory` and `forum.facade.ThreadDirectory` (reads only;
`byNumber` is FRM-03's; `PostDirectory`'s record, CMS-02's, already carries `errorText`, `coverKey` and `coverAlt`, plan
decision 40). New variable `OG_INDEX_HTML_PATH` (default
`/app/web/index.html` in the image): `application.yml`, `deploy/prod/compose.prod.yml`, `deploy/compose.yml` (`app` profile),
`deploy/prod/.env.example`, `docs/LOCAL_DEVELOPMENT.md`, and `scripts/check-env-example.sh` passes.

## 5. Security

Public, read-only, published and visible content only; drafts answer `404` like unknown slugs. Escaping is the whole defence
against markup in titles and descriptions, so it is tested per value. Nothing about members appears. Caddy keeps the security
headers and the beta `X-Robots-Tag` on these responses; the app adds none. The general request limiter applies.

## 6. Frontend

— (the SPA is unchanged; `usePageTitle` still sets `document.title` after load, ADR 0013). D: `deploy/prod/Caddyfile`:
a matcher for `GET`/`HEAD` with `Accept *text/html*` on `/posts/*/` and `/forum/t/*/*` proxied to `app:8080` before the SPA
fallback; the Dockerfile already copies `frontend/dist` to `/app/web` (CI builds the frontend first), so the default path needs no
image change; `frontend/public/og-default.png` added. No Vite dev proxy: dev uses the SPA directly, and the preview tags are checked
on the compose `app` profile with `curl -A "facebookexternalhit/1.1"`.

## 7. Result
