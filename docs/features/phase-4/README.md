# Phase 4 — Migration and launch

| | |
|---|---|
| Status | Done |
| Mode | Lite ([features/README.md](../README.md) §7) |
| Modules | content (post and series import, read facades for page head tags); notification (Kit subscriber import); app (head tags for every public page, ADR 0034); frontend (admin import pages, error and maintenance pages, Playwright launch tests); deploy (Caddy old-path rules, error pages, cut-over hosts, launch and cut-over checks, the `e2e` CI job); scripts (`import-blog.sh`, `compare-urls.sh`) |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 4 |
| Goal | Every old URL works on the platform; the domain moves: the URL comparison report is all green; subscribers imported; `edgefromzero.com` served by the VPS, the static site one DNS change away |

## 1. Scope

Delivers the tools and the configuration of the move from the static blog (`../edgefromzero.dev`, Astro on Cloudflare
Pages) to the platform:

- **MIG-01** the post and series import: a script builds an Import bundle from the old repository, an Administrator
  uploads it on `/admin/import/posts`, post by post, dry run first ([ADR 0033](../../adr/0033-the-post-import-is-a-bundle-uploaded-post-by-post-from-the-admin-area.md));
- **MIG-02** the old paths the platform does not serve the same way: Caddy rules and one reviewed redirect file;
- **MIG-03** the URL comparison script, and the server-written head tags (title, description, Open Graph, canonical)
  of every public page the old sitemap lists, without which a comparison over plain HTTP cannot match
  ([ADR 0034](../../adr/0034-head-tags-for-every-public-page-of-the-old-sitemap.md));
- **MIG-04** the Kit subscriber import in the admin area;
- **MIG-05** launch hardening: Playwright launch tests against the production compose (in CI), the security-header and
  rate-limit check, the local restore drill, the 500 and maintenance pages, a privacy-policy draft;
- **MIG-06** the cut-over: DEPLOYMENT.md §10 complete, the Caddy hosts that answer `301` after the switch, the check
  script the owner runs after the DNS change.

Left to the owner (WAITING_ON_USER): running the import and the comparison against the real old site (W17, W18; the old
repository is not on this machine), the privacy text (W15), the real restore drill from R2 (W19), the DNS switch (L2),
the OAuth apex callbacks (L3), the Kit export (L1), the image-scan tool (A8). The phase is complete without them: every
piece runs on fixtures and the local stack. Left to later: syntax colours (CMS-17, A1), Giscus comments (ADR 0020, never
imported), deleting posts that vanished from the old site (the import never deletes), an uptime monitor (OPS-13, A6).

## 2. Order of work

Every feature runs on `feat/phase-4/build` (built in a worktree branch `feat/<ID>-<name>`, squash-merged, §10).

| # | Feature | Spec | Depends on | Branch | Status |
|---|---|---|---|---|---|
| 1 | MIG-03 Old-vs-new URL comparison | [MIG-03](MIG-03-old-vs-new-url-comparison.md) | — | `feat/phase-4/build` | Done |
| 2 | MIG-04 Newsletter import | [MIG-04](MIG-04-newsletter-import.md) | — | `feat/phase-4/build` | Done |
| 3 | MIG-01 Import posts and series | [MIG-01](MIG-01-import-posts-and-series.md) | — | `feat/phase-4/build` | Done |
| 4 | MIG-02 Redirects for old paths | [MIG-02](MIG-02-redirects-for-old-paths.md) | MIG-03 | `feat/phase-4/build` | Done |
| 5 | MIG-05 Launch hardening | [MIG-05](MIG-05-launch-hardening.md) | MIG-02 (Caddyfile order) | `feat/phase-4/build` | Done (unverified: the CI job `e2e`) |
| 6 | MIG-06 DNS cut-over | [MIG-06](MIG-06-dns-cut-over.md) | MIG-01 – MIG-05 | `feat/phase-4/build` | Done |

Why this order:

- MIG-01, MIG-03 and MIG-04 are independent: different packages (content `importing`, content `facade` + app `seo`,
  notification `newsletter`), so they build together in wave 1. MIG-01 is merged last of the wave because it touches the
  most shared files.
- MIG-02 after MIG-03: `compare-urls` accepts a listed redirect read from MIG-02's `old-site-redirects.caddy`
  (decision 15); MIG-02's test runs the comparison with that file.
- MIG-05 after MIG-02 in the merge order only: both edit the Caddyfile (MIG-05 adds `handle_errors`).
- MIG-06 last: its checklist runs the import (MIG-01, MIG-04), the comparison (MIG-03), the old-path check (MIG-02) and the
  launch check (MIG-05); its Caddy hosts sit beside MIG-05's error pages.

### Waves

At most 3 features at once, each in its own worktree (§10). Every dependency sits in an earlier wave; within a wave the
features are independent. Merge in the order listed.

| Wave | Features | Shared files the merges will meet |
|---|---|---|
| 1 | MIG-03, MIG-04, MIG-01 | `deploy/prod/Caddyfile` (MIG-03 the `@preview` matcher, MIG-01 a `handle` with a larger body for the import path); admin `router`/menu (`frontend/src/app/groups/admin.tsx` and the admin layout: MIG-04 and MIG-01 each add one route and one menu entry); `errorMessages.ts` (one line per new code); `application.yml` (MIG-01 `spring.servlet.multipart.max-request-size`); `ARCHITECTURE.md` §6.4 audit row (MIG-04 `newsletter.imported`, MIG-01 `post.imported`, `series.imported`); `.github/workflows/ci.yml` (MIG-03 and MIG-01 each add one `node --test` step to the `deploy-files` job) |
| 2 | MIG-02, MIG-05 | `deploy/prod/Caddyfile` (MIG-02 the old-path rules and the `import` line, MIG-05 `handle_errors`); `deploy/prod/compose.prod.yml` (MIG-02 mounts the redirect file, MIG-05 none expected); `deploy/prod/deploy.sh` (MIG-02 copies the redirect file); `.github/workflows/ci.yml` (MIG-05 the `e2e` job) |
| 3 | MIG-06 | — |

`api.ts` is never merged by hand: regenerated after each merge (`sh scripts/gen-api.sh`). `errorMessages.ts` is typed
(`Record<ErrorCodeValue, string>`), so a lost or doubled line fails `typecheck`. `SecurityConfig` needs no change: the
import endpoints sit under `/api/v1/admin/**` (authenticated, permission on the application method); the head-tag routes
of ADR 0034 are plain GET pages served by `OpenGraphController`'s paths, public like today's.

### Slices and hand-overs

Slices: A = backend of the first module, B = a second backend module, C = frontend, D = deploy files and scripts.
Migration prefix: the feature's files would be `V<prefix>00__…` in each module folder it touches (unique per feature,
after Phase 3's last prefix `V2026121315`); **no Phase 4 feature is expected to need a migration** (decisions 9, 16:
`posts.source_hash`, the `IMPORT` Revision reason and the `kit` subscriber source already exist). "dn" = decision n of
§3. A `(hand-over from X)` line is an acceptance criterion with a test in the receiving spec.

- **MIG-03** `V2026121403` (no migration) · A content: read facades `content.facade.SeriesDirectory` and
  `content.facade.TopicDirectory` (new files, d14) · B app: `OpenGraphController` routes for every public page of the old
  sitemap, `<link rel="canonical">` on every injected page, `404` for an unknown series or topic (d14, ADR 0034) · D:
  the `@preview` matcher in the Caddyfile; `scripts/compare-urls.sh` + `scripts/compare-urls/*.mjs` with `node --test`
  tests over a local fixture server; the CI step (d15). Gives: (to MIG-02) `--expected-redirects`; (to MIG-06) the
  comparison run.
- **MIG-04** `V2026121404` (no migration) · A notification: the Kit CSV reader, dry run and import (d16), audit
  `newsletter.imported` · C: `/admin/newsletter/import`.
- **MIG-01** `V2026121401` (no migration expected) · A content: package `content.importing` (series upsert, post
  import with conversion, source hash, outcomes, audit), the two admin endpoints (d4–d12) · D: `scripts/import-blog.sh`
  and `scripts/import-blog/build-bundle.mjs` with a fixture old site and `node --test` tests; the Caddy `handle` for the
  import path's body size; the CI step · C: `/admin/import/posts` (folder picker, dry-run table, import with progress).
- **MIG-02** `V2026121402` (no migration) · D: Caddy rules (d13): `/pagefind/*` `410`, `/sitemap-0.xml` `301`,
  `…/index.html` `301`, numbered post-list pages, the `/series/` and `/topics/` index paths, the trailing-slash matcher
  widened; `deploy/prod/old-site-redirects.caddy` (one reviewed `redir` per line) imported by the Caddyfile, mounted by the
  compose file and copied by `deploy.sh`; `deploy/prod/test/check-old-paths.sh`. (hand-over from MIG-03)
  `compare-urls --expected-redirects deploy/prod/old-site-redirects.caddy` accepts a listed `301`.
- **MIG-05** `V2026121405` (no migration) · C: the route error page (500), `frontend/public/maintenance.html`, the
  Playwright launch specs `frontend/e2e/launch/*.spec.ts` (d17) · D: Caddy `handle_errors` (d21); `deploy/e2e/compose.e2e.yml`;
  `deploy/prod/test/check-launch.sh` (d18); `deploy/backup/test/restore-drill.sh` (d20); the `e2e` CI job; the
  privacy-policy draft (d22); DEPLOYMENT §9 drill line.
- **MIG-06** `V2026121406` (no migration) · D: Caddy `REDIRECT_HOSTS` site block (d23), `.env.example`, compose
  variable, `scripts/check-cutover.sh`, DEPLOYMENT.md §10 rewritten as the checklist, LOCAL_DEVELOPMENT rehearsal
  section.

## 3. Decisions

| # | Question | Options | Decision (taken) and reason | Recorded in |
|---|---|---|---|---|
| 1 | Parallel work and migration versions | Serial; waves | Waves of ≤ 3 in worktrees (the orchestrator's limit for this phase), squash-merged in listed order; one prefix per feature from `V2026121401` up, after Phase 3's last (`V2026121315`), reserved even though no migration is expected | §2 Waves, §10 |
| 2 | Phase 3 is not `Done` yet | Wait; build on a branch from `feat/phase-3/build` | Build on `feat/phase-4/build` (from `feat/phase-3/build`). Merge `origin/feat/phase-3/build` (or `origin/main` once Phase 3 merged) into the phase branch before each wave; the close merges into `main` only after Phase 3 is `Done` and merged, and only with the owner's yes | §10 |
| 3 | The old site is not on this machine | Stop; design against the documents | Design against its documented structure (ADR 0022, FEATURES, the CMS specs): the frontmatter field names of MIG-01 §3 are assumptions with aliases; the dry run lists every unknown frontmatter key and every piece of markup the conversion did not recognise, so the first real run shows what to adjust. Fixtures stand in for the old repository. The real run is the owner's step W17 | MIG-01, WAITING_ON_USER W17 |
| 4 | How the import reaches the platform | Script calls the API with a token; a command inside the app container; a bundle uploaded in the admin area | [ADR 0033](../../adr/0033-the-post-import-is-a-bundle-uploaded-post-by-post-from-the-admin-area.md): `scripts/import-blog.sh` builds an Import bundle (folder) from the old repository; the Administrator opens `/admin/import/posts`, picks the folder, the SPA sends the series, then one request per post, dry run first. Keeps ADR 0022's admin endpoint behind TOTP, needs no long-lived token, shows the dry run, keeps each request small | ADR 0033, MIG-01 |
| 5 | Request size of a post with images | One bundle upload; per post; per image | One multipart request per post (its `post` JSON part and its image files, each ≤ 10 MB as today); the request may reach 60 MB: Spring `max-request-size` 60 MB (the per-file limit stays 10 MB, so every other upload is unchanged) and a Caddy `request_body max_size 60MB` on `/api/v1/admin/content/import/*` only (12 MB elsewhere) | MIG-01 |
| 6 | Bundle format | — | `bundle.json` (`formatVersion` 1, `sourceCommit`, `series[]` `{slug, yaml}`, `posts[]` `{slug, frontmatter` (the raw YAML text), `html` (the post's built `dist/posts/<slug>/index.html`), `images[]` `{name, ref, sha256, bytes}}`) and the image files under `posts/<slug>/`. The script only collects; the server parses (SnakeYAML, jsoup) | ADR 0033, MIG-01 |
| 7 | Images | Built `/_astro/*.webp`; the originals | The originals: Astro writes optimised copies under `/_astro/<name>.<hash>.<ext>` (often WebP, which ImageIO cannot read, ADR 0010), so the script bundles every image file of the post's folder and every root-relative image the built HTML names (from `dist/`); the server matches `/_astro/<name>.<hash>.<ext>` to the original `<name>.*`. PNG and JPEG only: another format refuses the post naming the file. Stored through `ImageProcessor` as Post images under `public/content/…`, the per-uploader quota not applied to the import; one image used twice in a post is stored once (by `sha256`) | MIG-01, ADR 0033 |
| 8 | Frontmatter mapping | — | `title`; `description` → Excerpt; `publishedAt` (aliases `pubDate`, `date`); `updatedAt` (`updatedDate`); `kind`; `topics` (names, through `TopicSlug`); `series`, `seriesPosition`; `youtubeId`; `repoRef`; `errorText`; `cover` (path, or `{src, alt}`) with `coverAlt`; `draft`. A date without a time is midnight UTC (as Astro's `z.coerce.date()` reads it). A missing required field or a value breaking CMS-01's rules refuses the post with the field named; unknown keys are warnings | MIG-01 |
| 9 | Author, status and events of an imported post | — | Author = the Administrator who runs the import (the owner wrote the old posts). `draft: true` → `DRAFT`; otherwise `PUBLISHED` with `published_at` = `first_published_at` = the frontmatter date, `updated_content_at` = `updatedAt` when later, Slug frozen; `content.post.published` (`firstPublication` true) creates the Discussion thread (ADR 0020). A Revision `IMPORT` per created or updated post; audit `post.imported` (actor the Administrator, target `post`/id, `after {slug, outcome}`). Digests list nothing old: they select by `published_at` in their period (derived) | MIG-01 |
| 10 | Re-running the import | Overwrite; skip; compare | **Source hash** = SHA-256 of the canonical import (the mapped fields as JSON in fixed key order, the converted body with each image reference replaced by the image's `sha256`, the cover's `sha256`), computed by the server, so a rebuild of the old site that only renames assets changes nothing. Equal → `UNCHANGED`, nothing written. Different → `UPDATED` (new `IMPORT` Revision; the Slug never changes; a published post stays published). Refused: a post edited on the platform since its last import (its title, Excerpt or body differ from the newest `IMPORT` Revision), a Slug held by a platform post without `source_hash` or by a Redirect's `from_path`, a post published here whose source says `draft`. A post missing from the bundle is left alone (the import never deletes or unpublishes) | MIG-01, ADR 0033 |
| 11 | Conversion of the built HTML | — | `content.importing.domain.OldSiteHtml` (jsoup): the first `<article>` (else `<main>`); its header (the `h1`, dates, topic links), the table of contents, copy buttons, heading anchor links, `script`, `style` dropped; Shiki `<pre>` → `<pre><code class="language-x">` with plain text (language from `data-language`, else a `language-x` class); a blockquote opening with `<strong>Note:</strong>` (`Warning:`, `Tip:`) → `<div data-callout="note">` without the label; an element with `data-youtube-id`, a `lite-youtube[videoid]` or an iframe of `youtube.com/embed/<id>` or `youtube-nocookie.com/embed/<id>` → `<div data-youtube-id="<id>">` (never an iframe); timestamp links to `youtube.com/watch?v=<id>&t=<n>s` kept; images re-pointed to `/media/content/…`; heading ids dropped (the post page makes its own); then `HtmlSanitizer` (POST policy). What the sanitizer removed beyond the known chrome is a warning (tag and count) | MIG-01, ADR 0022 |
| 12 | Series | — | `content/series/<slug>.yaml` (`title`, `description`, `status` `ongoing`/`completed`, default `ongoing`) sent first: created or updated by Slug (audit `series.imported`, `after {slug, outcome}`). A post's Lesson place: posts of a Series ordered by `seriesPosition` (ties by date), stored 1…n without gaps; a re-import reorders. A Series Slug not in the bundle or a post placed in another platform Series refuses the post | MIG-01 |
| 13 | Old paths the platform does not serve the same way | Redirect table rows; app routes; Caddy | Caddy only (the `content.redirects` table stays for post Slugs, Phase 2 decision 48): `/pagefind/*` → `410`; `/sitemap-0.xml` → `301 /sitemap.xml` (`/sitemap-index.xml` already `301`, `/rss.xml` served); `<path>/index.html` → `301 <path>/`; `/posts/<n>/` (digits) → `301 /posts/?page=<n>` (Astro's pagination); `/series/` and `/topics/` (no index page here) → `301 /posts/`; the trailing-slash matcher also covers them. Anything else the comparison finds goes into `deploy/prod/old-site-redirects.caddy`, one reviewed `redir <from> <to> 301` per line, imported by the Caddyfile | MIG-02 |
| 14 | Titles and descriptions of list pages over plain HTTP | Compare in a browser; server-written head tags | [ADR 0034](../../adr/0034-head-tags-for-every-public-page-of-the-old-sitemap.md): the Open Graph route (ADR 0013) also answers `/`, `/posts/`, `/series/<slug>/`, `/topics/<slug>/`, `/gotchas/`, `/about/`, `/privacy/`, `/terms/`, `/subscribe/`, `/search/` and `/forum`, and every injected page gets `<link rel="canonical">` (`APP_PUBLIC_URL` + the canonical path); an unknown Series or Topic answers `404`. A browser is not on this machine and a comparison must run in CI; the same tags improve share previews. Reads through new facades `SeriesDirectory`, `TopicDirectory`; the Site page's title through the existing public read. Texts: "<page> · <site.name>", the home page "<site.name>", descriptions from the Series description, "Posts about <Topic>." or `site.description`; adjusted to the old site's after W18's first comparison | ADR 0034, MIG-03 |
| 15 | The comparison tool | Shell with curl; Node; Java | `scripts/compare-urls.sh <old-base> <new-base> [--insecure] [--report <file>] [--expected-redirects <file>]` runs `scripts/compare-urls/compare-urls.mjs` (Node 22, built-in `fetch`, no dependency; regular expressions over the `<head>` only), tested with `node --test` against a local fixture server. URLs: the old `sitemap-index.xml` (and its child sitemaps) and `rss.xml` item links. Per URL: old `200`; new `200`, or exactly one `301` to a `200` page whose fields match, or to the target the expected-redirects file lists; `title` and `og:title` compared with a trailing `<sep> <site name>` removed (`|`, `·`, `—`, `–`, `-`); `meta description` exact (whitespace collapsed); `og:image` present on both and the new one answers `200` with an `image/*` type (values differ by design: the import re-keys images); canonical: the path equals the page's own path on each side. Markdown report, exit `1` on any difference, `2` on a usage error | MIG-03 |
| 16 | Kit CSV | — | Columns by header name (case and spaces ignored) with aliases: email (`email`, `email_address`), status (`status`, `state`), date (`created_at`, `subscribed_at`). Status `active`, `confirmed`, `cold` → `CONFIRMED`; `unsubscribed`, `cancelled`, `canceled`, `bounced`, `complained`, `blocked`, `inactive` → `UNSUBSCRIBED`; `unconfirmed`, `pending` → skipped (never confirmed, kept nowhere); another value → refused row. No status column → `400 NEWSLETTER_IMPORT_INVALID` unless `assumeConfirmed=true` (an "active subscribers" export). Two calls with the same file (`dryRun=true` stores nothing); ≤ 10 MB, ≤ 50 000 rows. Duplicates in the file merged (`UNSUBSCRIBED` wins). Existing platform rows are kept as they are, except `PENDING`, which takes the Kit status (its token cleared). New rows `source` `kit`, `confirmed_at` = Kit's date (else the import time); `unsubscribed_at` = the import time. No email is sent. Audit `newsletter.imported` with the counts only. A small RFC 4180 reader in the notification module (the journal's is the journal's; no shared copy until a third use) | MIG-04, ADR 0023 |
| 17 | Playwright launch tests | Run here; run in CI | Specs in `frontend/e2e/launch/` with `E2E_BASE_URL`, run against `deploy/prod/compose.prod.yml` + `deploy/e2e/compose.e2e.yml` (Mailpit, `DOMAIN=localhost`, a self-signed certificate made in the job, the bootstrap Administrator) by a new CI job `e2e` (builds the image with the plain Dockerfile on GitHub's runner; on pushes of `main` and `feat/phase-*/build`). Flows: register → verify (link from Mailpit's API) → thread → reply → report; publish (Administrator, TOTP codes computed in the test with Node's `crypto`, no library); journal import (Phase 3's MT5 fixture). This machine has no browser and its proxy breaks the plain image build: here the specs must pass `playwright test --list` and `typecheck`; the CI run is the check | MIG-05 |
| 18 | Security headers and rate limits | — | `deploy/prod/test/check-launch.sh <base> [--insecure]` (curl): HSTS, `nosniff`, `Referrer-Policy`, the exact CSP, no `Server` header, `X-Robots-Tag` while beta; `/actuator/health` and `/v3/api-docs` not served; failed logins past the budget → `429` with `Retry-After`; `/api/v1/public/pages/privacy` no longer the placeholder (fails until W15). Run by the `e2e` job (the privacy line as a warning there) and at the close; the Playwright run fails on a CSP violation in the console on the main pages | MIG-05 |
| 19 | Image scan | Trivy; Docker Scout; none | None is in ARCHITECTURE §2 (Scout also needs an account): not added; WAITING_ON_USER A8 asks to approve Trivy. Meanwhile `pnpm audit --prod --audit-level high` (CI already) and the pinned base images; the criterion waits on A8 | MIG-05, WAITING_ON_USER A8 |
| 20 | Restore drill | Scratch VPS from R2; locally | Locally, timed, with the fake S3 target of OPS-11 (`deploy/backup/test/fake-s3.mjs`): `deploy/backup/test/restore-drill.sh` backs up the running local production stack, starts empty volumes, runs `fetch.sh`, `pg_restore`, untars uploads and keys, starts the app, compares row counts; the time goes into DEPLOYMENT §9. The drill from R2 on a scratch VPS is W19 (after W4, W6) | MIG-05, WAITING_ON_USER W19 |
| 21 | 404, 500 and maintenance pages | — | 404: the SPA's not-found page (exists) plus a real `404` from the head-tag route for an unknown Post, Series or Topic (d14); other unknown paths stay the SPA's `200` shell (no SSR, ADR 0013). 500: a route `errorElement` page "Something went wrong" with a link home, no stack trace. Maintenance: Caddy `handle_errors 502 503 504` answers a page request with `/srv/web/maintenance.html` (static, no script, from `frontend/public/`), status `503` and `Retry-After: 60`; `/api/*` keeps its plain status, which the API client already shows as a generic error (a message added if it is missing) | MIG-05 |
| 22 | Privacy policy | Publish a text; leave to the owner | The text speaks for the owner (W15): MIG-05 writes a factual draft (what the platform keeps, why, how long, the Member's rights, from W15's list and the code) to `docs/PRIVACY_POLICY_DRAFT.md` and names it in W15; the owner edits and saves it at `/admin/pages/privacy`. `check-launch.sh` fails while the placeholder is live, so the cut-over checklist cannot pass without it | MIG-05, WAITING_ON_USER W15 |
| 23 | Hosts after the cut-over | A `CUTOVER` flag; a host list | `REDIRECT_HOSTS` (Caddy environment, default `redirect.invalid`): a second site block answers `301 https://{$DOMAIN}{uri}` for those hosts; after the switch `DOMAIN=edgefromzero.com`, `REDIRECT_HOSTS="www.edgefromzero.com beta.edgefromzero.com"`, `SITE_BETA=false`. Same Origin CA certificate (it must cover the apex and `*.edgefromzero.com`, checked in step 0 of §10). Replaces DEPLOYMENT §10's "behind `CUTOVER=true`". Members sign in again after the switch (the refresh cookie belongs to the beta host) | MIG-06 |
| 24 | Content rules in the import | Import as written; refuse; draft | The import never adds or rewrites text. A post whose body has a line opening with `Source:`, `Sources:`, `Credit:`, `Credits:`, `References`, `Via:` or the words "adapted from" is imported as a **Draft** with the match in its outcome (the content rule: no source credits), so the owner edits it here and publishes; "according to" and "based on" are warnings only (common in plain English). YouTube becomes the click-to-load placeholder (d11); images of public figures cannot be detected and stay the owner's responsibility | MIG-01 |
| 25 | Permissions | New permissions; existing | Existing: the post import needs `POST_PUBLISH` (it publishes), the subscriber import `NEWSLETTER_SEND`; both Administrator-only with TOTP. No identity change | MIG-01, MIG-04 |
| 26 | Admin pages | One import page; two | `/admin/import/posts` (MIG-01, menu "Import posts") and `/admin/newsletter/import` (MIG-04, beside the newsletter pages); admin chunk, gated by `<Can perm>` | MIG-01, MIG-04 |
| 27 | Script tests | Vitest; `node --test` | `node --test` (built into Node 22, no dependency) for `scripts/compare-urls/` and `scripts/import-blog/`; a step in CI's `deploy-files` job (with `actions/setup-node`) | MIG-01, MIG-03 |

## 4. Gaps and conflicts in the documents

1. ADR 0022 says the script "calls the admin import endpoint" without saying how it authenticates; staff tokens need TOTP
   and live 15 minutes in memory. Fixed: the Administrator uploads the bundle in the admin area (decision 4, ADR 0033).
2. ADR 0022 hashes "the source" for idempotency; a rebuild of the old site renames its assets, so a hash of the built HTML
   would mark every post changed. Fixed: the hash is over the converted content (decision 10).
3. ADR 0022 copies "images into storage"; Astro's built images are WebP copies, which ADR 0010's ImageIO cannot read.
   Fixed: the originals from the post folder (decision 7).
4. MIG-03 compares titles and descriptions over HTTP, but the SPA writes them in the browser for every page except posts
   and threads (ADR 0013). Fixed: server-written head tags for every page of the old sitemap (decision 14, ADR 0034).
5. ADR 0013's injected pages have no canonical link; MIG-03 compares it. Fixed: added on every injected page (ADR 0034).
6. MIG-02 says "every URL of the old site", but no list of the old URLs exists on this machine. Fixed: the known Astro
   patterns in Caddy and one reviewed redirect file filled from the first comparison (decision 13, W18).
7. DEPLOYMENT §10 step 1 speaks of a Caddyfile with the apex and `www` "behind `CUTOVER=true`"; Caddy cannot switch a site
   block by a flag. Fixed: `REDIRECT_HOSTS` (decision 23).
8. MIG-05 asks for an image scan; no scanner is in ARCHITECTURE §2. Fixed: A8 asks; the criterion waits (decision 19).
9. MIG-05 asks for a restore drill "from the R2 backup"; R2 needs W6. Fixed: local drill with the fake S3 target now, W19
   later (decision 20).
10. FEATURES' MIG-03 "the report is attached to the phase close": without the old repository the real report cannot be
    made here. Fixed: the close attaches the fixture run's report; the real report is W18, a precondition of the cut-over
    in DEPLOYMENT §10.
11. MIG-04's Kit export columns are not documented in the repository. Fixed: header names with aliases (decision 16); L1
    gains a line asking to check the importer's dry run on the real file.
12. GLOSSARY has no migration terms. Added with this plan: Old site, Import bundle, Source hash (Content), Kit import
    (Notification), Cut-over, URL comparison (Platform).

## 5. Money, accounts, secrets and missing tools

| Need | Fake or local adapter used now | Row in WAITING_ON_USER |
|---|---|---|
| The old repository `../edgefromzero.dev` (content, frontmatter names, built HTML) | A fixture old site under `scripts/import-blog/test/fixture-site/` (MDX folders, series YAML and a hand-written `dist/` in Astro's documented shape); the dry run reports what the conversion did not recognise | W17 (new) |
| The live old site and a live beta for the real comparison | A fixture "old site" served by the tests' local server; the local stack as the new site | W18 (new) |
| The Kit export | A synthetic CSV with every status and alias | L1 (existing; a line added) |
| An image scanner | None; `pnpm audit` and pinned images | A8 (new) |
| R2 for the restore drill | The fake S3 target of OPS-11 | W19 (new; after W4, W6) |
| The privacy text | A factual draft for the owner to edit | W15 (existing; the draft's path added) |
| DNS, Pages domain, OAuth apex callbacks, HSTS | Rehearsed locally with `DOMAIN=localhost` and `REDIRECT_HOSTS` | L2, L3, L5 (existing) |
| A browser for Playwright on this machine | None here; the CI `e2e` job runs them | — (CI) |
| The plain Docker image build on this machine (the HTTPS proxy breaks it) | The proxy-aware copy kept outside the repository, as at the Phase 2 close; the `e2e` job builds the plain one | — |

## 6. End-to-end check

At the close, on the cloud machine, the production compose locally (`DOMAIN=localhost`, the self-signed pair, Mailpit
through the e2e override) with the proxy-aware image (§5). Accounts: the bootstrap Administrator (TOTP), the Member
`amy` (verified).

1. Bundle: `sh scripts/import-blog.sh scripts/import-blog/test/fixture-site /tmp/bundle --skip-build` → `bundle.json`
   with the fixture's series and posts and their original images (no `/_astro/` WebP).
2. Import through the API as the Administrator (the requests the SPA sends): series, then each post with `dryRun=true` →
   outcomes `CREATED` for every post, warnings for the fixture's unknown frontmatter key and unknown embed, `REFUSED` for
   the fixture post with a WebP-only image; nothing stored (`GET /api/v1/public/posts` unchanged). The real import →
   the posts with their Slugs, dates, Kinds, Topics, Series positions, YouTube ids, Repo tags, Error texts, Covers and
   images under `/media/content/…`; the code block is `<pre><code class="language-python">`; the `Note:` blockquote is a
   `data-callout="note"` block; the YouTube embed is `data-youtube-id`; the timestamp link is kept; the draft fixture
   post answers `404` publicly and is absent from RSS and the sitemap; the credit fixture post is a Draft with its match
   named; each published post has its Discussion thread in "Blog discussions"; the audit log has `post.imported` and
   `series.imported`. The same run again → every post `UNCHANGED`, no new Revision, thread or audit entry. Edit one
   imported post here, re-run → that post `REFUSED` (edited on the platform).
3. Head tags: `curl -H 'Accept: text/html'` on `/`, `/posts/`, a Series, a Topic, `/gotchas/`, `/about/` → each page's
   title, description, `og:*` and canonical; an unknown Series → `404`.
4. Comparison: `scripts/compare-urls.sh http://127.0.0.1:<fixture port> https://localhost --insecure` with the fixture's
   old pages (titles and descriptions as the imported posts give) → exit `0` and a report with every URL green; a
   fixture page with a changed title → exit `1` naming that URL and field. The report is attached to §9.
5. Old paths: `sh deploy/prod/test/check-old-paths.sh https://localhost --insecure` → `/pagefind/x.js` `410`,
   `/sitemap-0.xml` and `/sitemap-index.xml` `301`, `/rss.xml` `200`, `/posts/<slug>/index.html` and `/posts/<slug>`
   `301` to `/posts/<slug>/`, `/posts/2/` `301` to `/posts/?page=2`, `/series/` and `/topics/` `301 /posts/`, a line of
   `old-site-redirects.caddy` answering its `301`.
6. Kit: dry run of the synthetic CSV → counts (confirmed, unsubscribed, skipped unconfirmed, refused rows with line and
   reason, duplicates merged, existing unchanged, pending upgraded), nothing stored; the import → rows `kit`
   `CONFIRMED`/`UNSUBSCRIBED`; again → all existing unchanged; no email in Mailpit; the audit entry `newsletter.imported`
   with counts only; an issue sent to confirmed subscribers reaches the imported confirmed ones only.
7. Launch check: `sh deploy/prod/test/check-launch.sh https://localhost --insecure` → headers, hidden actuator and API
   docs, `429` with `Retry-After` after the login budget; the privacy line fails until W15 (expected, recorded).
   `docker compose … stop app` → a post page answers `503` with `maintenance.html` and `Retry-After: 60`; start it again.
   A route that throws (test page) shows the error page.
8. Restore drill: `sh deploy/backup/test/restore-drill.sh` → row counts equal, the app healthy, the time printed and
   written to DEPLOYMENT §9.
9. Cut-over rehearsal: `DOMAIN=localhost`, `REDIRECT_HOSTS="www.localhost beta.localhost"`, `SITE_BETA=false` →
   `curl --resolve` on `www.localhost` and `beta.localhost` answers `301 https://localhost/<same path>`; no `X-Robots-Tag`;
   `robots.txt` allows; `scripts/check-cutover.sh https://localhost <fixture old base> --insecure` green.
10. Playwright launch tests: read the CI `e2e` job of the close's push (green), since this machine has no browser.
11. `SELECT count(*) FROM <schema>.event_dead_letters` → 0 in content, forum, notification.

## 7. Risks

| Risk | Mitigation |
|---|---|
| The old site's frontmatter names and built markup differ from the documented assumptions | Aliases; every unknown key and unrecognised element is a dry-run warning; the import refuses rather than guesses; W17 is the first real run, its findings become follow-ups before the cut-over |
| Old posts break CMS-01's rules (an Excerpt outside 50–160, a title over 70) | Refused with the field named; the owner fixes the source or creates the post by hand; the comparison then stays red for that URL until done |
| A comparison stays red on texts of list pages (home, Topic) that the old site wrote differently | The texts are constants of the head-tag route (ADR 0034), adjusted after the first real run (W18); the title comparison ignores the site-name separator |
| Imported WebP or GIF images | The post is refused naming the file; the owner converts it to PNG or JPEG in the bundle folder and re-runs |
| A large post exceeds 60 MB with its images | Refused with `413`; the owner shrinks the images; reported per post so the rest continues |
| The Playwright run can only happen in CI | The specs compile and type-check here; the `e2e` job runs on every push of the phase branch and is read before the next dispatch |
| Caddyfile edited by four features | Waves and merge order (§2); each feature keeps its block with a comment naming its ID; `caddy validate` in the deploy checks after every merge |
| Phase 3 still moving on its branch | Merge it before each wave (decision 2); Phase 4 touches Phase 3 code nowhere except reading its MT5 fixture in the e2e spec |
| The owner's DNS switch fails | DEPLOYMENT §10's rollback in 5 minutes (ADR 0021); the static site untouched for 30 days |

## 8. Carried over from earlier phases

Phase 3 has no closing report yet; its items are assigned here when it closes. From Phase 2's closing report and §10:

| Item | Assigned to |
|---|---|
| OPS-12: `frontend/public/og-default.png` (the old site's asset) missing | W17 (copied from the old repository on the owner's machine; the comparison flags the default `og:image` until then) |
| CMS-05: `TopicSlugTest` on typical names, not the old blog's Topics | MIG-01 (the dry run lists each Topic name and its Slug; checked on the real data in W17) |
| CMS-12: `TRADING_REPO_URL` default not checked against the old site | W17 (one line: compare with a Repo tag link of the old site) |
| CMS-11: the sitemap built in memory per request | Deferred (size far below the cap at launch) |
| CMS-15: `X-Robots-Tag` for `/preview` | MIG-05 (one Caddy header in the launch hardening; checked by `check-launch.sh`) |
| A thread whose author deleted their account shows "EdgeFromZero" | Deferred (not a launch blocker; Phase 2 open item stays) |
| Account emails dead-letter after about 3 s of SMTP outage | Deferred (Phase 2 open item stays) |
| The plain Dockerfile not built on the cloud machine | MIG-05 (the `e2e` CI job builds it on every push) |
| Playwright not run at the Phase 2 close | MIG-05 (the `e2e` job) |
| W12, W14 | The owner (WAITING_ON_USER) |

## 9. Closing report

Written by the close's end-to-end and documents steps (2b, 2c) on the Linux cloud machine (Docker, Java 21,
Node 22), 2026-12-12. Step 3 (retrospective, phase status), the commit and the merge are the orchestrator's.

### Features and review

- MIG-01, MIG-02, MIG-03, MIG-04, MIG-06 `Done`; MIG-05 `Done (unverified: the CI job e2e)`: its Playwright launch
  specs have never run in a browser (none here); the first run of the CI job `e2e` on the pushed phase branch decides it.
  No feature is `Blocked`. Every spec's criteria are ticked and its Result filled; MIG-01's criteria, left unticked by
  its worker although its Result and tests meet them, were ticked at the close. The first criterion of MIG-01 (the whole
  Old site, W17) and of MIG-05 (the launch as a whole: the CI run, A8, W15) stay open by design.
- The phase-wide code review (build-phase §3 step 1) was **not run**; each feature shipped with its own tests and its
  module checks (§10 Log).

### Checks run

| Check | Result |
|---|---|
| `(cd backend && ./mvnw clean verify)` (step 2a, the orchestrator's run, `/tmp/p4-full.log`) | BUILD SUCCESS in 3:32 min: 2375 unit + 1265 integration tests, 0 failures, 0 errors, 1 skipped (`TesseractChartImageReaderIT`, no `tesseract` on this machine); JaCoCo and `spotless:check` in the same run green |
| frontend `format:check`, `lint`, `typecheck`, `test`, `build` | green; `lint` 0 errors, 1 warning that predates the phase (`LineChart.tsx`); `test` 183 files, 1000 tests; `build` with the bundle check ok |
| `corepack pnpm exec playwright test --project launch --list` | lists `launch-setup` and the three `launch` flows (4 tests); the run itself is CI's `e2e` job |
| `check-env-example.sh` | 35 variables, all listed, none with a value |
| compose `config -q`: `deploy/compose.yml --profile app`; `compose.prod.yml` with `.env.example`; the Launch stack (`compose.prod.yml` + `deploy/e2e/compose.e2e.yml`, `e2e.env`) | all green; `sh -n` of the seven Phase 4 shell scripts green |
| `caddy validate` in `caddy:2.8.4-alpine` (throwaway self-signed pair at `/certs/origin.*`), `REDIRECT_HOSTS` default and `www.localhost beta.localhost`; `caddy fmt` | "Valid configuration" both; no format diff |
| `node --test`: `scripts/compare-urls/**/*.test.mjs`, `scripts/import-blog/test/*.test.mjs`, `scripts/check-cutover/test/*.test.mjs`; `check-old-paths.sh --lint-only` | 47/47, 11/11, 5/5; the redirect file valid (0 rules) |
| Docker image | the plain `backend/Dockerfile` cannot build here (proxy), and the proxy-aware copy kept outside the repository failed this time on Docker Hub's `429` for `node:22.12.0-bookworm-slim`. The close's image (outside the repository) took the runtime layer of the last local full build (`efz-platform-app:local`, built today from the same Dockerfile) and copied over this branch's jar (from the 2a verify), SPA build, `deploy/prod/`, `deploy/backup/` and entrypoint. The CI job `e2e` and `deploy.yml` build the plain image |
| Production compose locally (close-phase §3) | the Launch stack (the production compose file with the e2e override) with that image: postgres, app, caddy, mailpit healthy in 18 s; memory after the run: app 395 MiB, postgres 73 MiB, mailpit 27 MiB, caddy 22 MiB (4 GB budget). The `deploy/compose.yml --profile app up --build` run was not repeated: its `--build` needs the plain Dockerfile, and the Launch stack covers the production file |
| Playwright launch tests | **not run here** (no browser); CI job `e2e` |

### End-to-end check (§6)

Against the Launch stack (`https://localhost`, Mailpit on 8025), Python scripts calling the API as the SPA does, Mailpit's
API and `psql`, all outside the repository. Accounts: the bootstrap Administrator (invitation from Mailpit, TOTP set)
and `amy` (registered, verified). 63 checks passed, one failed on the first try (step 2's last check, below).

1. Bundle: green. `sh scripts/import-blog.sh scripts/import-blog/test/fixture-site /tmp/bundle --skip-build` (the
   plan's line had `--skip-build` first, which the script refuses with its usage line: corrected in §6) → 6 posts, 2
   Series, 5 images, the originals only (no `/_astro/` WebP), `sourceCommit` set.
2. Import: green. Dry run: Series `CREATED` (warning for `order`), posts `CREATED` ×4, `DRAFTED` (credit line named),
   `REFUSED` (`screenshot.webp` named), warnings for `heroLayout` and `<tweet-embed>`, Topics with Slugs; nothing stored.
   Import: the same outcomes; Slugs, dates (date-only → midnight UTC, `pubDate`/`date` aliases, `updatedAt`), Kinds,
   Topics, Series places (1, 2 in `trading-basics`; 1 in `python-tools`), YouTube id, Repo tag, Error text, Cover and
   three images under `/media/content/…` answering `200 image/*` through Caddy; `<pre><code class="language-python">`;
   `data-callout="note"`; `lite-youtube` → `data-youtube-id` with no iframe; the timestamp link kept. The draft and the
   credit post are `DRAFT`, the draft answers `404`, neither is in RSS or the sitemap; three Discussion threads in "Blog
   discussions"; audit `post.imported` ×5, `series.imported` ×2; one `IMPORT` Revision per stored post. Second run:
   every Series and post `UNCHANGED` (the WebP post `REFUSED`), no new Revision, thread or audit entry. Edit here: the
   re-run with the **same** source answered `UNCHANGED`, not `REFUSED` as §6 expects: decision 10 checks the Source hash
   first, and nothing is overwritten (the edit stays); with a changed source the post is `REFUSED` "edited on the
   platform" and the edit kept (MIG-01's integration test covers that case). Recorded as behaviour (MIG-01 Result), not
   changed.
3. Head tags: green. `/`, `/posts/`, both Series, two Topics, `/gotchas/`, `/about/` and the three posts: title,
   description, `og:title`, `og:image`, canonical `https://localhost<path>`; an unknown Series and Topic `404`. A
   Gotcha's title is its Error text (CMS rule), which the Old site may title differently: W18 shows it.
4. Comparison: green with a stand-in. A fixture old site outside the repository (the static blog's shape: sitemap index,
   one child sitemap, RSS, `| EdgeFromZero` titles, `/_astro/` images; texts as the imported posts and pages give).
   First run exit `1`: 10 pages differ only in `og:image`, since `og-default.png` is not in `frontend/public/` (the Old
   site's asset, W17; the SPA shell answers `200 text/html`). With a stand-in PNG put into the stack's web volume: exit
   `0`, report below. The same old site with one changed title: exit `1`, naming `/posts/what-is-an-edge/`, title and
   `og:title`.
5. Old paths: green. `check-old-paths.sh https://localhost --insecure` 24/24 (Pagefind `410`, sitemap parts and index
   `301`, `/rss.xml` `200`, `index.html` and bare post paths `301` to the slash form, `/posts/2/` → `/posts/?page=2`,
   Series and Topics index paths → `/posts/`); with one line appended to `old-site-redirects.caddy` for the run (then
   restored) 25/25, the line answering its `301`.
6. Kit: green. A synthetic CSV (alias headers `Email Address`, `State`, `Subscribed At`; 13 rows) against a `PENDING`
   and a `CONFIRMED` platform row: dry run 3 confirmed, 3 unsubscribed, 1 pending upgraded, 1 existing unchanged, 2
   skipped unconfirmed, 1 duplicate merged (`UNSUBSCRIBED` won), 2 refused rows with line and reason and no address;
   nothing stored. The import: the same counts, `kit` rows; again: 8 existing unchanged; no email to the imported
   addresses; `newsletter.imported` ×2 with counts only. An issue sent: 5 recipients, the 3 imported confirmed and the 2
   platform rows; no unsubscribed one.
7. Launch check: as expected. Every header, `/preview` noindex, the hidden actuator and API docs, `429` with
   `Retry-After` on the sixth failed login; the privacy line fails (W15). App stopped: a post page `503`,
   `Retry-After: 60`, `Cache-Control: no-store`, the CSP, the page without a script; `/api/*` `502`; after the start
   `200`. The route error page was not clicked (no browser): `RouteErrorPage.test.tsx` covers it.
8. Restore drill: green. `restore-drill.sh` (backup image built outside the repository at MIG-05): 103 tables equal, app
   ready; backup 1 s, restore 25 s; line added to DEPLOYMENT §9.
9. Cut-over rehearsal: green with two stand-ins. `SITE_BETA=false REDIRECT_HOSTS="www.localhost beta.localhost" sh
   deploy/e2e/stack.sh up` on the same volumes: both hosts `301 https://localhost/<path>?<query>`, no `X-Robots-Tag`,
   `robots.txt` allows. `check-cutover.sh https://localhost <fixture old site> --insecure`: first run 2 failed (the
   restart had copied the SPA again, removing the stand-in PNG; the privacy placeholder); with the PNG again and a
   stand-in privacy text written into `content.site_pages` of the throwaway stack: `Cut-over check: 0 failed`.
10. Playwright: not run here; CI job `e2e` of the close's push.
11. `event_dead_letters`: 0 in content, forum, notification, identity, journal and admin.

Stack, fixture server, containers, volumes and the throwaway certificate removed afterwards.

#### URL comparison report (fixture old site against the Launch stack)

| Result | Path | Status | Title | Description | og:title | og:image | Canonical |
|---|---|---|---|---|---|---|---|
| green | `/sitemap-index.xml` | ok (301 to /sitemap.xml) | – | – | – | – | – |
| green | `/sitemap-0.xml` | ok (301 to /sitemap.xml) | – | – | – | – | – |
| green | `/rss.xml` | ok (200) | – | – | – | – | – |
| green | `/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/about/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/gotchas/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/posts/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/posts/backtesting-without-lookahead/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/posts/fix-module-not-found/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/posts/what-is-an-edge/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/series/python-tools/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/series/trading-basics/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/topics/python/` | ok (200) | ok | ok | ok | ok | ok |
| green | `/topics/trading/` | ok (200) | ok | ok | ok | ok | ok |

**Summary:** 14 URLs: 14 green, 0 with differences, 0 broken on the old site.

The real report (Old site against beta) is W18, a precondition of the Cut-over (DEPLOYMENT §10 step 0).

### Fixes made at the close

No code change. Documents:

- `ARCHITECTURE.md`: §6.4 the audit actions `post.imported` and `series.imported` (MIG-01) and MIG-01 as a publisher of
  `content.post.published`; the duplicated CMS-06, CMS-15 and NTF-08 sentences of the audit row removed and a missing
  `;` before FRM-03 added; §3.2 the Administrator's imports; §4 the layout of `scripts/` and `deploy/prod/test/`; §9 the
  import's images without the per-uploader quota.
- `DEPLOYMENT.md` §9: the close's restore-drill line.
- This plan §6 step 1: the script's argument order. MIG-01 criteria ticked; close notes in the Results of MIG-01,
  MIG-05, MIG-06.
- Checked against the code with no change needed: DATABASE (MIG-01's `V202612140100` columns), LOCAL_DEVELOPMENT and
  `.env.example` (`REDIRECT_HOSTS`, the Launch stack, the Cut-over rehearsal), GLOSSARY (the Phase 4 terms), README (ADR
  0033, 0034), WAITING_ON_USER (W15, W17, W18, W19, A8, L1–L3).

### Retrospective

- The three waves ran without a blocked feature; the only hand-resolved conflicts were the CI `deploy-files` steps and
  the Caddyfile, where each feature kept its lines in a block marked with its ID. Proposal: keep the marked-block rule for
  every shared deploy file.
- Much of this phase can only be proven on the owner's machine or in CI (the old site, the real Kit export, a browser).
  Each feature built a fixture and a script the owner reruns (W17, W18), which kept the close checkable here. Proposal:
  plan an owner-run script for every check that depends on an outside system.
- CI on the runners failed several times on the Maven wrapper's download, not on the code. Fixed on the Phase 3 branch
  with retries and a fallback to the runner's Maven; read CI's run before trusting a red mark.
- MIG-05's launch tests run only in CI's `e2e` job, so it closes as `Done (unverified)` until that job is green.

### Open items

| Item | Proposal |
|---|---|
| MIG-05 unverified until the CI job `e2e` is green | Read the run of the close's push; fix a selector of the launch specs if one fails, then set MIG-05 `Done` |
| W17 the real import (frontmatter names, markup, Topic Slugs, `og-default.png`, `TRADING_REPO_URL`, drafts) | Owner, on the Mac with `../edgefromzero.dev`; its findings become fixes before the Cut-over |
| W18 the real comparison | Owner after W17; fills `old-site-redirects.caddy` and adjusts `PageTexts` (a Gotcha's title is its Error text) |
| W15 privacy text, W19 R2 drill, A8 image scan, L1 Kit export, L2 DNS switch, L3 OAuth apex callbacks | Owner (WAITING_ON_USER) |
| MIG-01: an `UPDATED` post's images stored again under new keys | Reuse an image whose `sha256` is already stored for the post, if re-imports become frequent |
| MIG-01: a post edited here with an unchanged source answers `UNCHANGED` | Consider a warning "edited on the platform since its import" on that outcome, so the dry run shows it |
| MIG-02: a Post Slug made only of digits is shadowed by `/posts/<n>/` → `?page=<n>` | Refuse such a Slug in `Slugs` (creation, Slug change, import) |
| `check-cutover.sh` prints `og:title` with HTML character references undecoded (`&#39;`) | Decode as `compare-urls` does (cosmetic) |
| MIG-06's suggestion: `caddy validate` in CI | A `deploy-files` step with a throwaway pair, default and two redirect hosts |
| The plain Dockerfile cannot build here; Docker Hub rate-limits base pulls | Keep the close-only image recipe outside the repository; CI builds the plain image |

## 10. Orchestrator notes

### Standing constraints

**Machine.** This Linux cloud machine has Docker, Java 21 and Node 22. Start Docker with
`(dockerd > /tmp/dockerd.log 2>&1 &)` when `docker info` fails; in `frontend/` run `corepack pnpm <x>`. There is **no
browser for Playwright** here (the launch tests run in CI's `e2e` job only), and the machine's HTTPS proxy breaks the
plain Docker image build (use the proxy-aware copy kept outside the repository for local stacks, as at the Phase 2
close; never commit it). Every other check runs here, so features are `Done`, not `Done (unverified)`, except a check
that only CI can run (MIG-05's Playwright run): read the CI run of the push before calling it green. Integration tests
take times from the application `Clock`. Start every session with `git fetch origin` and `git pull --ff-only` on
`feat/phase-4/build`.

**The old site is not here.** `../edgefromzero.dev` is missing on this machine: never try to fetch or build it; work from
the fixtures. Never edit or write to the old repository or the Pages project (ADR 0021).

**Outside systems.** Nothing in this phase acts on DNS, Cloudflare, the VPS, GitHub settings, Kit or Resend: those are
owner steps in WAITING_ON_USER (L1–L5, W15, W17–W19, A8). No library or outside service beyond ARCHITECTURE §2.

**Phase 3 alongside (decision 2).** Before each wave starts, merge `origin/feat/phase-3/build` (once Phase 3 is merged:
`origin/main`) into `feat/phase-4/build` (a merge, never a rebase), resolve with one integration sub-agent, run the
touched modules' checks, push. **Phase 4 merges into `main` only after Phase 3 is `Done` and merged, and only with the
owner's yes.**

**Parallel waves.** A wave's features start together (at most 3), each in `.worktrees/<ID>` (excluded through
`.git/info/exclude`) on branch `feat/<ID>-<name>` created from the current `feat/phase-4/build`, never from `main`, and
never pushed. In a worktree, fresh sub-agents build the slices one after another (as listed in §2); the worker does not
commit to the phase branch. The orchestrator merges finished features in the wave's listed order: `git merge --squash
feat/<ID>-<name>` into `feat/phase-4/build`, conflicts resolved by one integration sub-agent, then `sh
scripts/gen-api.sh`, the module checks of every module the feature touched (`-Dmodule=<m>`; `-Dmodule=app` for MIG-03),
`spotless:check`, the frontend checks, the deploy checks (`check-env-example.sh`, both compose `config -q`, `caddy
validate` of the Caddyfile in `caddy:2.8.4-alpine`), the `node --test` suites of `scripts/`; one commit per feature,
`git pull --ff-only` before the push, push. Never force-push. Remove the worktree and its branch after the merge.

**Shared files.** `api.ts` is never merged by hand. ARCHITECTURE §6.4: a worker adds only its own audit actions to the
`<module>.audit.recorded` row. `errorMessages.ts`: one line per new code. The Caddyfile: each feature's block carries a
comment with its ID; a later feature of a wave merges the phase branch into its worktree before its D slice.

**Rules carried from Phases 1–3.** `@SpringBootTest` outside `app` names `PlatformApplication` and `@Import`s nested test
configurations; web-slice tests name their controllers and import `SecurityConfig` with `WebSliceSecurityTestConfig`;
integration tests assert only on rows they created (imported Slugs carry a per-test prefix); never a per-class
rate-limit budget; controllers avoid generic method names (`importOldSitePost`, `importKitSubscribers`); every endpoint
gets the five cases (success, validation error, forbidden, not found where it applies, business-rule conflict).

**Close.** Three sub-agents: checks (full `clean verify` once), end-to-end and deploy (§6), documents; each appends a Log
line here. The §9 report lists the retrospective's proposals, attaches the fixture comparison report and records W17/W18
as the real runs.

### Open follow-ups

- W17: the first real import on the owner's machine decides the frontmatter aliases and conversion rules to adjust
  (MIG-01 §7 lists what to check); `og-default.png`, `TRADING_REPO_URL` and the real Topic Slugs are checked there too.
- MIG-01: images of an `UPDATED` post are stored again under new keys and the old ones wait for the weekly sweep; if re-imports become frequent, reuse an image whose sha256 is already stored for the post.
- W18: the first real comparison fills `deploy/prod/old-site-redirects.caddy` and adjusts the list pages' texts (ADR 0034).
- A8: add the image scan to CI once Trivy is approved.
- MIG-02: a Post Slug made only of digits is shadowed by the numbered-page rule (`/posts/<n>/` → `?page=<n>`); the content module could refuse such a Slug.
- MIG-05: read the first run of the CI job `e2e` after the push (the Playwright launch specs never ran in a browser; a
  selector may need a fix); the job calls MIG-02's `check-old-paths.sh`, so MIG-02 merges first.
- MIG-06: the close's end-to-end step 9 rehearses the cut-over with the real image (`SITE_BETA=false
  REDIRECT_HOSTS="www.localhost beta.localhost" sh deploy/e2e/stack.sh up`, posts imported) and runs
  `check-cutover.sh https://localhost <fixture old base> --insecure`. Done at the close with the real app (§9, step 9).
- The phase merges into `main` only after Phase 3 is `Done` and merged, and with the owner's yes (decision 2).

### Log

- Plan written (6 features in 3 waves; ADR 0033, 0034; W17, W18, W19, A8).
- MIG-03 built in its worktree: content facades `SeriesDirectory`, `TopicDirectory`, `SitePageDirectory`; head tags and a
  canonical link on every public page of the old sitemap (`app.seo`, `PageTexts`); the Caddy `@preview` matcher;
  `scripts/compare-urls.sh` with 39 `node --test` tests and the CI step; content and app module checks green.
- MIG-04 Done: Kit CSV import (`notification.newsletter.kitimport`), dry run and one-transaction upsert, audit `newsletter.imported`, `/admin/newsletter/import`; deviations in its §7 (`refusedCount`, a status column always read).
- MIG-01 Done: `content.importing` (series and post endpoints, dry run, Source hash), `scripts/import-blog.sh` with a fixture old site and `node --test`, `/admin/import/posts`; migration `V202612140100` (series_lessons source columns, a deviation); content verify 213/0, frontend checks green.
- MIG-02 Done: Caddy old-path rules (`# MIG-02` block above the trailing-slash matcher: Pagefind `410`, sitemap parts, `index.html`, numbered post pages, Series/Topics index paths), `deploy/prod/old-site-redirects.caddy` (no rule yet) imported, mounted by both compose files and copied by `deploy.sh`; `deploy/prod/test/check-old-paths.sh` (+ `--lint-only`); 8 `node --test` tests incl. the MIG-03 hand-over; `caddy validate` and a live Caddy run green.
- MIG-05 Done (unverified: the CI job `e2e`): route error page, the `502`–`504` message, `maintenance.html` with Caddy
  `handle_errors` (security headers as a snippet), `/preview` noindex; the Launch stack (`deploy/e2e/`), the Playwright
  launch specs (setup + three flows), `check-launch.sh`, `restore-drill.sh` (locally: 103 tables equal, restore 19 s),
  the CI job `e2e`, the privacy-policy draft; deviations in its §7 (launch check after the Playwright run).
- MIG-06 Done: Caddy `REDIRECT_HOSTS` site block (`# MIG-06`, default `redirect.invalid`, `301 https://{$DOMAIN}{uri}`),
  the variable in both compose files and `.env.example`, `scripts/check-cutover.sh` with 5 `node --test` tests and the CI
  step, DEPLOYMENT §10 as the checklist, LOCAL_DEVELOPMENT "Cut-over rehearsal", L2/L3 reworded; `caddy validate`
  (default, two hosts) and a Caddy-level rehearsal with a stand-in app green; the real-image rehearsal is the close's
  step 9.
- Close 2b/2c: end-to-end §6 on the Launch stack with an image of the current code (outside the repository: the last
  local runtime layer plus this branch's jar and SPA, Docker Hub refused the base pulls): steps 1–9 and 11 green (step
  2's same-source re-run after an edit is `UNCHANGED`, recorded; steps 4 and 9 with a stand-in `og-default.png`, step 9
  with a stand-in privacy text), restore drill 25 s, cut-over rehearsal `0 failed`; deploy checks, `caddy validate`,
  `node --test` 47/11/5, frontend checks green; Playwright and the phase-wide review not run; docs synced (ARCHITECTURE
  §3.2, §4, §6.4, §9; DEPLOYMENT §9); §9 drafted. Nothing left running.
