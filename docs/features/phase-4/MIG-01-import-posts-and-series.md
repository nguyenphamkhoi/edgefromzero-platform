# MIG-01 — Import posts and series

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | content (+ frontend, scripts, deploy) |
| Status | Done |
| Depends on | — |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 4, MIG-01 |

Slices: A content · D scripts and deploy · C frontend. Migration prefix `V2026121401` (no migration expected). Decisions
3–12, 24–27 of the [phase plan](README.md); [ADR 0022](../../adr/0022-posts-imported-from-the-static-site-html.md) as
refined by [ADR 0033](../../adr/0033-the-post-import-is-a-bundle-uploaded-post-by-post-from-the-admin-area.md).

## 1. Goal

The owner moves every post and series of the old site into the platform with identical Slugs and dates: a script builds
an Import bundle from the old repository, and an Administrator uploads it on `/admin/import/posts`, sees the dry run, and
imports; running it again changes nothing.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/admin/content/import/series` | `POST_PUBLISH` (TOTP) | JSON `{dryRun, series: [{slug, yaml}]}` (≤ 200) | `200 {items: [{slug, outcome, reasons[], warnings[]}]}` | `400 VALIDATION_FAILED`, `403` |
| POST | `/api/v1/admin/content/import/posts?dryRun=` | `POST_PUBLISH` (TOTP) | multipart: part `post` (JSON `{slug, frontmatter, html, images: [{name, ref, sha256, bytes}]}`), files `images` (filename = `name`; omitted on a dry run) | `200 {slug, outcome, postId, reasons[], warnings[], topics: [{name, slug}]}` | `400 VALIDATION_FAILED`, `403`, `413` |

Method names: `importOldSiteSeries`, `importOldSitePost`. `outcome`: `CREATED`, `UPDATED`, `UNCHANGED`, `DRAFTED` (created
or updated as a Draft by decision 24), `REFUSED`. A refused post is a `200` with its reasons, so the SPA's loop goes on; a
malformed request is a `400`. A dry run computes the same outcome and stores nothing.

## 3. Rules and acceptance criteria

- [ ] ADR 0022: every post of `../edgefromzero.dev/content/posts` and the series of `content/series/*.yaml` imported with identical slugs, dates, kinds, topics, series positions, YouTube ids, `repoRef`, `errorText`, covers and images; code blocks keep their language and get the copy button; `> **Note:**` callouts become callouts; timestamp links kept; drafts stay drafts; re-running changes nothing; each published post gets its Discussion thread (ADR 0020)
- [x] `scripts/import-blog.sh <old-repo> <out-dir> [--skip-build]` copies the old repository to a temporary folder (the original is only read), runs `npm ci && npm run build` there (skipped with `--skip-build` when `dist/` exists, as in the fixture), and writes the Import bundle (decision 6): `bundle.json` and `posts/<slug>/<files>`; it prints the number of posts, series and images and exits non-zero when a post folder has no built page (derived)
- [x] `scripts/import-blog/build-bundle.mjs` (Node 22, no dependency) reads each `content/posts/<slug>/index.mdx`'s frontmatter text (between the first two `---` lines), the built `dist/posts/<slug>/index.html`, the image files of the post folder and every root-relative `<img src>` of the built page that is not under `/_astro/` (from `dist/`), with their `sha256`; series from `content/series/*.yaml`; `sourceCommit` from `git rev-parse HEAD` when available. Tests with `node --test` over `scripts/import-blog/test/fixture-site/` (derived)
- [x] Series first: created or updated by Slug from the YAML (`title`, `description`, `status` `ongoing`/`completed`, default `ongoing`); unchanged → `UNCHANGED`; a field breaking CMS-04's rules → `REFUSED` with the field (decision 12, derived)
- [x] Frontmatter mapping of decision 8 with SnakeYAML: `title`, `description` → Excerpt, `publishedAt`/`pubDate`/`date`, `updatedAt`/`updatedDate`, `kind`, `topics`, `series`, `seriesPosition`, `youtubeId`, `repoRef`, `errorText`, `cover` (path or `{src, alt}`) with `coverAlt`, `draft`; a date-only value is midnight UTC; unknown keys are warnings; a missing or invalid value refuses the post naming the field (CMS-01's rules: title ≤ 70, Excerpt 50–160, Kind, Error text for a Gotcha, 1–5 Topics, Cover alt) (derived)
- [x] Topics found or created by name through `TopicSlug.of`; the outcome lists each Topic name with its Slug, so the real run shows the Slugs to compare with the old site's (Phase 2 carry-over, derived)
- [x] Conversion of decision 11 in the pure domain class `OldSiteHtml` (jsoup), unit-tested on fixture pages: the article (else `main`), the header and chrome dropped, Shiki blocks → `<pre><code class="language-x">` with the code's plain text and line breaks, `Note:`/`Warning:`/`Tip:` blockquotes → `data-callout`, YouTube embeds → `<div data-youtube-id>`, timestamp links kept, heading ids dropped, then `HtmlSanitizer` (POST policy); every element the sanitizer removed beyond the known chrome is a warning with its tag and count (derived)
- [x] Images (decision 7): `/_astro/<name>.<hash>.<ext>` resolved to the bundled original `<name>.*`, root-relative paths to the bundled file of the same path; each stored once per post (by `sha256`) through `ImageProcessor` as a Post image under `public/content/…` with the image's `alt`, and the body re-pointed to `/media/content/…`; the Cover the same, `cover_alt` from the frontmatter; the per-uploader quota is not applied; a referenced image missing from the request, a `sha256` that does not match the bytes, or a format other than PNG or JPEG refuses the post naming the image (derived)
- [x] Status (decision 9): `draft: true` → `DRAFT`; else `PUBLISHED` with `published_at` = `first_published_at` = the date, `updated_content_at` = `updatedAt` when later, Slug frozen, `content.post.published` with `firstPublication: true` (so CMS-08 creates the Discussion thread); author = the calling Administrator; one Revision `IMPORT` per created or updated post; `posts.source_hash` set (derived)
- [x] Series Lessons (decision 12): the posts of a Series in `seriesPosition` order (ties by date) stored as positions 1…n without gaps; a re-import reorders; a Series Slug not imported yet, or the post already in another Series not from the import, refuses the post (derived)
- [x] Source hash (decision 10) computed by the server over the canonical import (mapped fields as JSON in fixed key order, the converted body with each image reference replaced by its `sha256`, the Cover's `sha256`); equal to the stored one → `UNCHANGED` with nothing written (no Revision, no event, no audit); different → `UPDATED` (a published post stays published; a Draft whose source is now published is published with the source date and the event) (derived)
- [x] Refused (decision 10): the post was edited here since its last import (title, Excerpt or body differ from its newest `IMPORT` Revision); the Slug belongs to a platform post with no `source_hash`, or is the `from_path` of a Redirect; published here but `draft` in the source. A post absent from the bundle is never touched (derived)
- [x] Content rule (decision 24): a line opening with `Source:`, `Sources:`, `Credit:`, `Credits:`, `References`, `Via:` or the words "adapted from" → the post is imported as a Draft (`DRAFTED`) with the matching line in its reasons; "according to" and "based on" are warnings only; the import never edits text (derived)
- [x] Audit (decision 9): `post.imported` (actor the Administrator, target `post`/id, `after {slug, outcome}`) for `CREATED`, `UPDATED`, `DRAFTED`; `series.imported` (`series`/id, `after {slug, outcome}`) for a created or updated Series; nothing for `UNCHANGED`, `REFUSED` or a dry run (derived)
- [x] Imported posts keep their old dates, so digests (by `published_at` in their period), the RSS and the sitemap order them as the old site did; a test shows a digest run lists none of them (derived)
- [x] Request limits (decision 5): the request ≤ 60 MB (`spring.servlet.multipart.max-request-size: 60MB`, the file limit unchanged at 10 MB) and Caddy `request_body max_size 60MB` on `/api/v1/admin/content/import/*` only; a larger request → `413` (derived)
- [x] Tests: each endpoint's five cases (success; `400` on a malformed part; `403` for an Author and for a token without TOTP; refused outcome for an unknown Series; `REFUSED` for an edited post); the whole fixture imported twice gives `UNCHANGED` the second time; a fixture post with a WebP-only image is refused; the outbox row of `content.post.published` is written in the import's transaction (derived)

## 4. Data and events

No new table or column: `content.posts.source_hash`, `post_revisions.reason = 'IMPORT'`, `post_images`, `series`,
`series_lessons`, `topics`, `post_topics` (DATABASE §5). Package `content.importing` (`api`, `application`
`ImportOldSite`, `domain` `OldSiteHtml`, `ImportedFrontmatter`, `SourceHash`, `ImportOutcome`, `infrastructure`). It
writes through the content module's own stores and the Post workflow's publish path (no SQL of another schema). Event:
`content.post.published` (v1, existing) for each new publication. ARCHITECTURE §6.4: the audit actions `post.imported`
and `series.imported` added to the `<module>.audit.recorded` row.

## 5. Security

`POST_PUBLISH` (Administrator, TOTP) on both application methods; not rate-limited beyond the global budget. The HTML is
untrusted input: only `HtmlSanitizer`'s output is stored; YAML parsed with SnakeYAML's `SafeConstructor` (no types),
a frontmatter ≤ 20 000 characters, an HTML page ≤ 2 MB, ≤ 50 images per post. Image bytes only through `ImageProcessor`.
No credentials or tokens in the bundle.

## 6. Frontend

Admin chunk: `/admin/import/posts` ("Import posts" in the admin menu, `<Can perm="POST_PUBLISH">`). A folder picker
(`<input type="file" webkitdirectory>`) reads `bundle.json`; "Dry run" sends the series, then each post with
`dryRun=true` one at a time, and lists the outcomes in a table (Slug, outcome, reasons, warnings, Topics) with counts;
"Import" sends the series, then each post whose dry-run outcome is `CREATED`, `UPDATED` or `DRAFTED` with its image files,
with a progress bar, and shows the final table; one refused or failed post does not stop the others. Tests: the table
from mocked outcomes, the import skips `UNCHANGED` and `REFUSED`, an error row on a `413`.

## 7. Result

Built in three slices.

- **A content**: package `content.importing`.
  - The endpoints are `POST /api/v1/admin/content/import/series` (JSON) and `…/import/posts` (multipart: `post` and
    `images`, query `dryRun`). Both need `POST_PUBLISH`.
  - The domain classes are `ImportedFrontmatter`, `OldSiteHtml`, `BundleImages`, `SourceCredits`, `SourceHash`,
    `ImportedSeries` and `SafeYaml`.
  - The application service is `ImportOldSite`; the store is `JdbcImportStore`.
  - Audit actions `post.imported` and `series.imported`; event `content.post.published` when a post becomes published.
- **D scripts and deploy**:
  - `scripts/import-blog.sh` and `scripts/import-blog/build-bundle.mjs` build the bundle (Node 22, no dependency).
  - A fixture old site in `scripts/import-blog/test/fixture-site/` (six posts, two Series), with 11 `node --test`
    tests. CI's `deploy-files` job runs them.
  - Caddy allows a 60 MB body on the import path; Spring's `max-request-size` is 60 MB (one file stays 10 MB).
- **C frontend**: `/admin/import/posts` (menu "Import posts").
  - A folder picker reads the bundle. "Dry run" checks the Series and every post. "Import" sends the Series and the
    `CREATED`, `UPDATED` and `DRAFTED` posts with their images.
  - The page shows a progress bar, an outcome table with counts, and an error row per failed request.

Checks:

- `./mvnw clean verify -Dmodule=content`: 213 tests, 0 failures; `OldSiteImportIT` has 15 tests. Line coverage of
  `content.importing` is 96 %.
- `spotless:check` passed; `node --test` 11/11 passed; `caddy validate` passed.
- Frontend: `typecheck`, `lint`, `format:check`, `test` and `build` passed.

Deviations:

- **A migration** (`V202612140100__content_series_lessons_source.sql`):
  - `series_lessons` gets `source_position` and `source_date`, so the import can order imported Lessons and keep
    hand-placed ones after them.
  - `JdbcSeriesStore.saveLessons` became an upsert, so a manual reorder keeps both columns.
- **Frontmatter**:
  - `kind` has no default (a post without it is refused).
  - `seriesPosition` is required with `series`.
- **Series**: an unknown Series is a warning on a dry run (the Series request of a dry run creates nothing) and a
  refusal on the real import.
- **Credit lines**:
  - A published post whose source gains a credit line is refused, not drafted, so a live post is never unpublished
    by an import.
  - A `DRAFTED` post's slug is frozen like a published one: it keeps the Old site's URL.
- **Unpublished posts**: an `UNPUBLISHED` post stays unpublished when its source changes (`UPDATED`).
- **Images**:
  - On `UPDATED` the images are stored again under new keys; the old files are left to the weekly image sweep.
  - An image without alt text only gets a warning.
- **Script**: a draft that the Old site does not build is left out of the bundle, with a warning.
- **Tests**: the `413` is tested through the configured multipart limits (`MultipartProperties`), since MockMvc does
  not enforce them.
- **YAML**: SnakeYAML is used as the dependency Spring Boot already brings, with `SafeConstructor` and limits; it is
  not added to the pom.

To check on the owner's machine (W17):

- the real frontmatter names against decision 8;
- the built markup of a code block, a callout, a YouTube embed, a timestamp link and the article header against
  decision 11;
- the Topic Slugs;
- the image originals of `/_astro/` files;
- `og-default.png` copied to `frontend/public/`;
- the `TRADING_REPO_URL` default;
- whether the Old site builds its drafts.

Phase close (2026-12-12): the criteria above are ticked from the tests listed and the close's end-to-end run (plan §6
steps 1–2, §9): the fixture bundle imported through the API on the Launch stack with the real image, dry run first,
twice, with every field, image, Discussion thread, audit entry and Revision checked. The first criterion (the whole Old
site) waits on W17, the real run. Found at the close: a post edited here whose source has **not** changed answers
`UNCHANGED` (nothing written, the edit kept), since decision 10 compares the Source hash first; the refusal "edited on
the platform" comes once the source changes. Kept as is (nothing is overwritten either way), noted for W17.
