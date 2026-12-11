# CMS-18 — Site pages

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Planned |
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

- [ ] Administrator-managed pages: About, Privacy policy, Terms, at fixed slugs (`/about/`, `/privacy/`, `/terms/`); same editor and sanitizer; linked in the footer
- [ ] The three rows exist after migration, seeded with clearly marked placeholder text (WAITING_ON_USER W15); the slugs cannot be created, renamed or deleted: there is no endpoint for it and `site_pages_slug_uq` plus `site_pages_slug_chk` (`about`/`privacy`/`terms`) hold it (derived)
- [ ] Save: `title` 1–100 and not blank, `bodyHtml` through `HtmlSanitizer` POST policy (≤ 300 000 characters); an image in a site page follows the same rule as a post (only `/media/content/`) (derived)
- [ ] Two Administrators saving with the same `version`: one wins, the other gets `409 PAGE_VERSION_CONFLICT` (derived)
- [ ] The public read returns the stored sanitized HTML as is, never a draft concept: there is none, a saved page is live at once (derived)
- [ ] Audit `page.updated` (actor, target `page`/slug, `after {title, bodyLength}`; no body text) (derived)
- [ ] The footer of `PublicLayout` links the three pages with their titles from a static list (the links must not wait for the API); an unknown path under these routes shows the not-found page (derived)
- [ ] Tests: each endpoint's five cases (forbidden: Author, Moderator; Administrator without `mfa`), a `<script>` in the body is stripped, version conflict, the public read of all three slugs and `404` for another slug, the migration seed (derived)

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
