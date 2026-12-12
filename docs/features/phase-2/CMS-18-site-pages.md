# CMS-18 — Site pages

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Done |
| Depends on | CMS-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-18 |

Slices: A content · C frontend

## 1. Goal

An Administrator edits the About, Privacy policy and Terms pages with the Post editor; every visitor reads them at fixed
addresses and finds them in the footer.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/pages/{slug}` | public | — | `200 {slug, title, bodyHtml, updatedAt}` | `404` (any slug but `about`, `privacy`, `terms`) |
| GET | `/api/v1/admin/pages` | `SITE_SETTINGS`, `mfa: true` | — | `200 [{slug, title, updatedAt}]` (always three) | `403` |
| GET | `/api/v1/admin/pages/{slug}` | `SITE_SETTINGS`, `mfa: true` | — | `200 {slug, title, bodyHtml, version, updatedAt}` | `403`, `404` |
| PUT | `/api/v1/admin/pages/{slug}` | `SITE_SETTINGS`, `mfa: true` | `{title, bodyHtml, version}` | `200` the same | `400 VALIDATION_FAILED`, `403`, `404`, `409 PAGE_VERSION_CONFLICT` |

Controller methods `readSitePage`, `listSitePages`, `findSitePageForEdit`, `saveSitePage`.

## 3. Rules and acceptance criteria

- [x] Administrator-managed pages: About, Privacy policy, Terms, at fixed slugs (`/about/`, `/privacy/`, `/terms/`); same editor and sanitizer; linked in the footer
- [x] The three rows exist after migration, seeded with clearly marked placeholder text (WAITING_ON_USER W15); the slugs cannot be created, renamed or deleted: there is no endpoint for it and `site_pages_slug_uq` plus `site_pages_slug_chk` (`about`/`privacy`/`terms`) hold it (derived)
- [x] Save: `title` 1–100 and not blank, `bodyHtml` through `HtmlSanitizer` POST policy (≤ 300 000 characters); an image in a site page follows the same rule as a post (only `/media/content/`) (derived)
- [x] Two Administrators saving with the same `version`: one wins, the other gets `409 PAGE_VERSION_CONFLICT` (derived)
- [x] The public read returns the stored sanitized HTML as is, never a draft concept: there is none, a saved page is live at once (derived)
- [x] Audit `page.updated` (actor, target `page`/slug, `after {title, bodyLength}`; no body text) (derived)
- [x] The footer of `PublicLayout` links the three pages with their titles from a static list (the links must not wait for the API); an unknown path under these routes shows the not-found page (derived)
- [x] Tests: each endpoint's five cases (forbidden: Author, Moderator; Administrator without `mfa`), a `<script>` in the body is stripped, version conflict, the public read of all three slugs and `404` for another slug, the migration seed (derived)

## 4. Data and events

Migration `backend/src/main/resources/db/migration/content/V202612110700__content_site_pages.sql` creates `content.site_pages` (S, V: `slug`,
`title`, `body_html`; `site_pages_slug_uq`, `site_pages_slug_chk`) and `V202612110701__content_site_pages_seed.java` (Java
seed, ids by `Ids`, `ON CONFLICT (slug) DO NOTHING`) inserts the placeholders. No event. Audit: `content.audit.recorded` with
`page.updated`. No personal data: nothing to export or delete.

## 5. Security

`SITE_SETTINGS` (Administrator) with `mfa: true` on every admin method. The public read exposes only the three fixed slugs
and sanitized HTML (rendered with `RichTextView`). Admin can write HTML only through the sanitizer.

## 6. Frontend

`admin` chunk, menu "Pages" behind `<Can perm="SITE_SETTINGS">`: `/admin/pages` (`SitePagesPage`: the three pages and last
edit) and `/admin/pages/:slug` (`SitePageEditorPage`: title field and `RichTextEditor variant="post"`, save with version,
conflict message). `public` chunk (no editor import): `/about/`, `/privacy/`, `/terms/` (`SitePage`: fetch by slug, title
through `usePageTitle`, `RichTextView`, not-found on `404`), trailing-slash rule of CMS-12; `PublicLayout` footer links
"About", "Privacy policy", "Terms". Hooks in `features/admin/sitepages/api.ts` and `features/blog/api.ts`.

## 7. Result

Slices A (content) and C (frontend) done.

- A content: migration `V202612110700__content_site_pages.sql` (`site_pages` with `site_pages_slug_uq`,
  `site_pages_slug_chk`, `site_pages_title_chk`) and the Java seed `db.migration.content.V202612110701__content_site_pages_seed`
  (About, Privacy policy, Terms with a one-line text starting "Placeholder:", W15). Package `content.sitepage`: domain
  `SitePage.rewrite` (title trimmed, 1–100), `ManageSitePages` (`listSitePages`, `findSitePageForEdit`, `saveSitePage`,
  `SITE_SETTINGS` on each), `ReadSitePages.readSitePage` (public), `JdbcSitePageStore` (one conditional `UPDATE … WHERE
  id AND version`), `SitePageController`, error code `PAGE_VERSION_CONFLICT` (409). The body goes through
  `HtmlSanitizer` POST (≤ 300 000 characters by Bean Validation); audit `page.updated` with `after {title, bodyLength}`.
  Tests: `SitePageTest` (3) and `SitePagesIT` (14: the seed and both constraints, the public read of the three slugs and
  `404`, each admin endpoint's cases with Author, Moderator and Administrator without `mfa` forbidden, a `<script>`
  stripped and an own `/media/content/` image kept, the audit entry without the body text, a stale version and two
  concurrent saves: one `200`, one `409`).
- C frontend: `features/blog/{types,api}.ts` (`SITE_PAGES` static list, `useSitePage`), `features/blog/pages/SitePage`
  (public chunk, `RichTextView`, the not-found page on `404`), routes `/about/`, `/privacy/`, `/terms/` wrapped in
  `app/TrailingSlashRoute.tsx` (the path without its slash is replaced client-side, query and fragment kept); footer
  links in `PublicLayout` from `SITE_PAGES`; admin `features/admin/sitepages` (`/admin/pages` list, `/admin/pages/:slug`
  editor with `LazyRichTextEditor variant="post"`, version, conflict reload), menu item "Pages" behind `SITE_SETTINGS`;
  `PAGE_VERSION_CONFLICT` message. Tests: `SitePage`, `TrailingSlashRoute`, `PublicLayout` footer, `SitePagesPage`,
  `SitePageEditorPage` (save with version, blank title, conflict, `404`, no permission).
- Checks: `./mvnw clean verify -Dmodule=content` (89 unit, 47 integration tests), `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (378), `build` with the bundle check green.

Deviations:

- The public read answers `Cache-Control: public, max-age=60`, as `/api/v1/public/site` does: a browser that cached the
  page may show the old text for up to a minute after a save (the editor's own tab refetches at once).
- "An image follows the same rule as a post" is the sanitizer's rule (an own upload under `/media/<module>/…`); posts do
  not narrow it to `/media/content/` either.
- `TrailingSlashRoute` lives in `app/TrailingSlashRoute.tsx` (CMS-12's spec names `app/router.tsx`), so it can be tested
  alone; CMS-12 reuses it for its paths. Caddy's `301` for `/about`, `/privacy`, `/terms` stays with CMS-12, whose
  Caddyfile list already names them.
- A forbidden caller gets `403` before a slug is checked, so an unknown slug answers `403` to a non-Administrator.
