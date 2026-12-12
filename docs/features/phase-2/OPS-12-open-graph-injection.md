# OPS-12 — Open Graph injection

| | |
|---|---|
| Phase | 2 — Community |
| Module | app (+ deploy) |
| Status | Done |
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

- [x] ADR 0013: `/posts/<slug>/` and `/forum/t/<n>/<slug>` HTML requests return `index.html` with escaped title, description, image, URL, type; unknown or draft → 404 with the plain shell; redirect-table slug → 301; tested with a crawler user agent and a script-injection title
- [x] The canonical post route is the trailing-slash form (CMS-12, decision 16); the app maps `/posts/{slug}/` and also answers `/posts/{slug}` the same way, as a fallback when a request reaches it without Caddy's `301` of the bare form (ADR 0013 and FEATURES amended to the slash form) (derived)
- [x] Tags written: `<title>` (`<title> · <site name>`), `<meta name="description">`, `og:title`, `og:description`, `og:image` (with `og:image:alt` for a cover), `og:url`, `og:type` (`article`), `og:site_name`, `twitter:card` (`summary_large_image`); the build's `<title>` and description meta are replaced and the other tags inserted before `</head>`; the rest of the file is byte-identical, so the SPA boots as usual (derived)
- [x] Post: title is the display title (Error text for a gotcha), description the excerpt, image the cover as an absolute `<platform.public-url>/media/…` URL (a `public/content/…` key maps to `/media/content/…`) or `<public-url>/og-default.png`, `og:url` the canonical post URL (derived)
- [x] Thread: title the thread title, description the `excerpt` of `ThreadDirectory.byNumber` (FRM-03: the first post's plain text) collapsed to one line and cut at 160 characters with `…`, image the default, `og:url` the canonical thread URL; no author, no personal data (derived)
- [x] Every inserted value is HTML-escaped for text and attributes (`& < > " '`); a post titled `<script>alert(1)</script>` appears as `&lt;script&gt;…` and the response holds no `<script>alert` (derived, tested)
- [x] Order of decisions for a post path: published post → `200`; else `PostDirectory.resolveRedirect(path)` → `301`; else `404`. A Draft, Scheduled, In review or Unpublished slug is indistinguishable from an unknown one (derived)
- [x] Thread: lookup by number through `ThreadDirectory`; a visible thread with another slug in the URL gets `301` to the canonical slug, query string dropped (derived)
- [x] `index.html` is read once from `platform.seo.index-html-path` (`OG_INDEX_HTML_PATH`); when the file is missing the app still starts, logs one warning, and these routes answer `503` (derived, so local runs and tests without a build work)
- [ ] `frontend/public/og-default.png` is the old site's `public/og-default.png` (the owner's own asset), served by Caddy at `/og-default.png` (plan decision 35)
- [x] (hand-over from CMS-06) `content.facade.PostDirectory.resolveRedirect(path)` returns the new path of an old slug, or empty
- [x] (hand-over from CMS-02, FRM-03) `PostDirectory.findPublishedBySlug` gives the display-title parts, excerpt and cover of plan decision 40, `ThreadDirectory.byNumber` the thread's title, slug and excerpt; neither record is changed here
- [x] Tests: unit test of the tag writer (escaping of every value, missing optional parts, collapse and cut); integration tests with a fixture copy of the real `frontend/index.html` and the header `User-Agent: facebookexternalhit/1.1`: published post, cover and no cover, script-injection title, draft slug `404`, old slug `301`, thread `200`, wrong thread slug `301`, hidden thread `404`, missing template `503`; a check that Caddy's matcher text parses (`caddy validate`, noted in Result)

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

Slices A (app) and D (deploy) done; no migration (`V2026121202` unused), no event, no job, no error code, no OpenAPI
change (`@Hidden`).

- A app: package `app.seo`. `IndexHtmlTemplate` reads `platform.seo.index-html-path` (`OG_INDEX_HTML_PATH`, default
  `/app/web/index.html`; `../frontend/dist/index.html` in the `local` profile) once at start-up as UTF-8; a missing or
  unreadable file, or one without `</head>`, logs one warning and leaves it empty. `OpenGraphTags` (record) builds the
  tags of a Post (`forPost`: display title, excerpt, cover through `StorageKey.publicUrl()` →
  `<public-url>/media/content/…` with `og:image:alt`, else `<public-url>/og-default.png`, `og:url`
  `<public-url>/posts/<slug>/`) or a Thread (`forThread`: title, excerpt on one line cut at 160 code points, default
  image, `<public-url>/forum/t/<n>/<slug>`; no author) and `writeInto(html)` replaces the head's `<title>` (`<title> ·
  <site name>`, the `site.name` setting) and description meta, or inserts them, and inserts `og:title`,
  `og:description`, `og:image`, `og:image:alt` (cover only), `og:url`, `og:type` `article`, `og:site_name`,
  `twitter:card` `summary_large_image` before `</head>`; every value is escaped (`& < > " '`), the rest of the file is
  unchanged. `PreviewPages` decides: Post → `findPublishedBySlug` → page, else `resolveRedirect("/posts/<slug>/")` →
  `301`, else the shell with `404`; Thread → number `[1-9][0-9]{0,17}` → `ThreadDirectory.byNumber` → page, other slug →
  `301` to the canonical path (query dropped), else `404`; no template → `503`. `OpenGraphController` (`@Hidden`,
  `renderPostPreviewPage` on `/posts/{slug}/` and `/posts/{slug}`, `renderThreadPreviewPage` on
  `/forum/t/{number}/{slug}`; HEAD through Spring MVC) maps the sealed result: `text/html;charset=UTF-8`,
  `Cache-Control: no-cache` on every answer, a relative `Location`. `SecurityConfig` unchanged (`anyRequest().permitAll()`,
  the general rate limiter applies).
- D deploy: `Caddyfile` matcher `@preview` (`method GET HEAD`, `header Accept *text/html*`, `path_regexp
  ^/(?:posts/[^/]+/|forum/t/[^/]+/[^/]+)$`) proxied to `app:8080` before the SPA fallback (after the `301` of the bare
  post form); `OG_INDEX_HTML_PATH` in `compose.prod.yml`, the compose `app` profile and `.env.example`;
  `check-env-example.sh` passes (33 variables). The Dockerfile is unchanged (it already copies `dist` to `/app/web`).
- Tests: `OpenGraphTagsTest` (18: Post with cover and alt, Gotcha without cover, blank alt left out, Thread, blank
  excerpt, collapse, 160 kept, 161 cut, cut after a space, emoji never split, null, escaping of every character, every
  tag written and placed before `</head>`, every other byte unchanged, a template without title or description, markup
  in every value escaped, `$` and `\` written literally, no `</head>` refused), `IndexHtmlTemplateTest` (4: file read
  unchanged, missing, no `</head>`, not UTF-8), `OpenGraphIT` (11, fixture `src/test/resources/seo/index.html` = a copy
  of `frontend/index.html`, header `User-Agent: facebookexternalhit/1.1`: Post with cover and without, the bare form
  answers the same, HEAD, `<script>alert(1)</script>` title and a site name with `& <…>` escaped, Draft, In review,
  Scheduled, Unpublished, unknown and invalid slugs → the unchanged shell with `404`, old slug `301` (both forms), a
  Redirect to a Draft → `404`, Thread `200` with the cut description, wrong slug `301` without the query, hidden,
  pending, deleted, unknown, non-numeric, `0` and 20-digit numbers → `404`), `OpenGraphMissingTemplateIT` (2: both
  routes `503`, the app still starts). Line coverage of `app.seo`: 100 %.
- Caddy: `caddy validate` in `caddy:2.8.4-alpine` → "Valid configuration"; a live check there with a stand-in upstream:
  `/posts/x/` and `/forum/t/12/a-slug` with `Accept: text/html` reach the app, `/posts/x` answers `301` then reaches the
  app, the same paths without `text/html` (no `Accept`, `application/json`), `/posts/`, `/posts/a/b/`,
  `/forum/t/12/a-slug/` and `/forum/t/12/a-slug/x` get the SPA; the security headers stay on proxied answers.
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=app` (58 unit, 28
  integration tests, green), `spotless:check` green, `sh deploy/prod/test/check-env-example.sh` green. No frontend
  file changed, so no frontend check ran; `gen-api.sh` not needed (`@Hidden`).
- Deviations: (1) a fourth class, `PreviewPages`, holds the decisions so the controller stays thin (CODING_RULES) and
  `OpenApiDocumentIT` can mock its one dependency; the controller is a `@RestController` for the same reason; (2) "cut at
  160 characters with `…`" is read as at most 160 code points with the `…` included, trailing space dropped before it;
  (3) a Thread with a blank first-post text takes its title as description; (4) the Post `301` drops the query, as the
  Thread's does; (5) `Cache-Control: no-cache` is sent on the `404`, `301` and `503` answers too, so a later publish or
  a changed Redirect shows at once; (6) MockMvc keeps a HEAD answer's body (the servlet container drops it), so the
  HEAD test checks status and headers only; (7) the test template is set once in the test `application.properties`
  (`platform.seo.index-html-path`), so the main integration tests share the cached context; (8) glossary term "Share
  preview" added; code and docs say "Open Graph tags" (the glossary keeps "preview tag" for the Beta badge's avoid list).
- Open: `frontend/public/og-default.png` is not added: the old site (`../edgefromzero.dev`) is not on the build machine,
  so its `public/og-default.png` (decision 35) could not be copied. Until it is, `og:image` of a Post without a cover and
  of every Thread points to a missing file (the crawler shows no image). Follow-up in the plan's §10.
