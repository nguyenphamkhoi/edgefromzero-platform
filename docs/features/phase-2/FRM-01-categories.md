# FRM-01 — Categories

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Done |
| Depends on | P0 (permission `CATEGORY_MANAGE`, plan decision 13) |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-01 |

Slices: A forum · C frontend

## 1. Goal

An Administrator creates, edits, orders and deletes forum Categories; every visitor sees them at `/forum` with their
counts and latest activity. The system Category "Blog discussions" exists from the first start and cannot be deleted.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/forum/categories` | public | — | `200 [{id, slug, name, description, colour, whoCanStart, qaMode, system, threadCount, latest}]` by `position`, then name; `latest = {number, slug, title, lastReplyAt}` or null | — |
| GET | `/api/v1/admin/forum/categories` | `CATEGORY_MANAGE` (`mfa: true`) | — | `200 [… + position, version]` | `403` |
| POST | `/api/v1/admin/forum/categories` | `CATEGORY_MANAGE` | `{name, slug, description, position, colour, whoCanStart, qaMode}` | `201 {category}` | `400 VALIDATION_FAILED`, `403`, `409 CATEGORY_SLUG_TAKEN` |
| PUT | `/api/v1/admin/forum/categories/{id}` | `CATEGORY_MANAGE` | `{name, description, position, colour, whoCanStart, qaMode, version}` | `200 {category}` | `400`, `403`, `404 CATEGORY_NOT_FOUND`, `409 CATEGORY_SYSTEM_PROTECTED`, `409 CONFLICT` (stale `version`) |
| DELETE | `/api/v1/admin/forum/categories/{id}` | `CATEGORY_MANAGE` | — | `204` | `403`, `404 CATEGORY_NOT_FOUND`, `409 CATEGORY_SYSTEM_PROTECTED`, `409 CATEGORY_NOT_EMPTY` (added by FRM-03) |

`whoCanStart` is `EVERYONE` or `STAFF`. Method names: `listPublicCategories`, `listAdminCategories`, `createCategory`,
`updateCategory`, `deleteCategory`.

## 3. Rules and acceptance criteria

- [x] Admin CRUD (name, slug, description, order, colour, who may start threads: everyone / staff; Q&A mode on or off); system category "Blog discussions" cannot be deleted; `/forum` lists categories with counts and latest activity
- [x] Name 2–50 characters, slug 2–40 (`[a-z0-9]` runs joined by `-`), description at most 300, colour `#rrggbb`, position 0–9999; each broken rule answers `400 VALIDATION_FAILED` (derived)
- [x] The slug is fixed at creation (`/forum/c/<slug>` links must keep working); a duplicate slug, also under concurrency, answers `409 CATEGORY_SLUG_TAKEN` through the constraint name `categories_slug_uq` (derived)
- [x] The migration seeds "Blog discussions" (`system_key BLOG_DISCUSSIONS`, slug `blog-discussions`, `who_can_start STAFF`, not Q&A, fixed id); its name, description, colour and position can be edited, its slug, `whoCanStart` and `qaMode` cannot, and it cannot be deleted: `409 CATEGORY_SYSTEM_PROTECTED` (derived)
- [x] The public list is readable by guests, in `position` order; the staff endpoints refuse a Member and a staff token without `mfa` (derived)
- [x] `CategoryStore.systemCategory(BLOG_DISCUSSIONS)` returns the seeded category and fails fast when it is missing (derived; used by CMS-08)
- [x] Category create, update and delete write audit `category.created`, `category.updated`, `category.deleted` with `before`/`after` of the changed fields (derived)
- [x] Until FRM-03 exists the public list returns `threadCount: 0` and `latest: null`; (hand-over to FRM-03) FRM-03 fills both from `forum.threads` of status `VISIBLE` only (derived)

## 4. Data and events

DATABASE §6 `categories` (S, V): `slug`, `name`, `description`, `position`, `colour`, `who_can_start`
(`EVERYONE`/`STAFF`), `qa_mode`, `system_key` (`BLOG_DISCUSSIONS`/`TRADE_REVIEWS`/null). Constraints: `categories_slug_uq`,
`categories_system_key_uq` (partial, where not null), checks on `who_can_start`, `system_key` and the colour format.
Migration `V202612110200__forum_categories.sql` (create and seed). Package `com.edgefromzero.forum.category`
(`{api,application,domain,infrastructure}`, `CategoryStore`, `CategoryErrorCode`). No event is published; the audit entries
travel as `forum.audit.recorded`.

## 5. Security

`CATEGORY_MANAGE` on the application methods (Administrator only, `mfa: true`). The public list exposes no staff data.
Name and description are plain text, rendered as text. Every admin change is audited. Stale edits are refused by `@Version`.

## 6. Frontend

Public chunk: `/forum` (`ForumHomePage`: one card per Category with colour, name, description, "Q&A" badge, thread count and
a link to the latest thread; an empty state), `usePageTitle("Forum")`. Admin chunk: `/admin/forum/categories`
(`CategoriesAdminPage`: table, create and edit dialog with zod validation, delete confirmation that shows the server's
refusal), menu entry gated by `<Can perm="CATEGORY_MANAGE">`. Error messages added to `errorMessages.ts`. Tests: the page
renders the list, the dialog shows field errors, the system row has no delete button.

## 7. Result

Slices A (forum) and C (frontend) done.

- A forum: migration `V202612110200__forum_categories.sql` (`categories` with every DATABASE column, the checks, the
  partial unique index `categories_system_key_uq`, `categories_position_idx`; seeds "Blog discussions" with the fixed id
  `0193b5a0-0000-7000-8000-000000000001`; DATABASE §6). Package `forum.category`: domain `Category` (`create`, `edit` →
  `Changes(before, after)`, `checkDeletable`), `CategoryDetails` (the field rules), `CategorySlug`, `WhoCanStart`,
  `SystemKey`; application `ManageCategories`, `CategoryStore` (with `systemCategory(SystemKey)`), `CategoryErrorCode`,
  views `CategoryView`, `AdminCategoryView`, `LatestThread`; api `CategoryController`; infrastructure
  `JdbcCategoryStore`, `CategoryConfig` (`categories_slug_uq` → `CATEGORY_SLUG_TAKEN`). Audit `category.created`,
  `category.updated`, `category.deleted` through `forum.audit.recorded` (ARCHITECTURE §6.4).
- API (operation ids): `listPublicCategories`, `listAdminCategories`, `createCategory`, `updateCategory`,
  `deleteCategory`. New codes `CATEGORY_NOT_FOUND` (404), `CATEGORY_SLUG_TAKEN`, `CATEGORY_SYSTEM_PROTECTED` (409); a stale
  `version` is `409 CONFLICT`.
- Tests: `CategoryTest` (details, slug, aggregate), `ManageCategoriesTest` (fake store and directory, mocked
  `AuditRecorder`), `CategoriesIT` (seed and `systemCategory`, constraints, each endpoint's cases, MFA, guest read, six
  concurrent creates of one slug, audit rows in `forum.outbox_events`). `forum.category` domain + application line
  coverage 98 %.
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=forum` (70 unit, 18 IT),
  `spotless:check`, `sh scripts/gen-api.sh`.
- C frontend: `features/forum` (`api.ts` `forumKeys`, `useForumCategories`; `types.ts`; `ForumHomePage` at `/forum`
  in the public group: a card per Category with the colour bar, name linking to `/forum/c/<slug>`, description, "Q&A"
  tag, thread count and the latest thread's link, an empty state). `features/admin/categories` (`api.ts`
  `categoriesKeys`, `useAdminCategories`, `useCreateCategory`, `useUpdateCategory`, `useDeleteCategory`, each change
  invalidating the admin and the public list; `schemas.ts` with the API's limits; `CategoryDialog` for create and edit;
  `CategoriesAdminPage` at `/admin/forum/categories` with a table, no delete button on the system row and a delete
  confirmation that shows the server's refusal). Menu "Forum categories" (`CATEGORY_MANAGE`), `CATEGORY_MANAGE` added to
  `ADMIN_ENTRY_PERMS`, three lines in `errorMessages.ts`. Tests: `ForumHomePage`, `CategoriesAdminPage` (list, system
  row, permission fallback, field errors, create, edit of the system category, refused delete), `schemas`.
- Verified 2026-12-11 (frontend, Linux cloud machine): `corepack pnpm format:check`, `lint`, `typecheck`, `test` (51
  files, 297 tests), `build` with the bundle check green.
- Deviations: (1) Categories are read and written with `JdbcTemplate` like every store (no JPA `@Version`): an edit is
  `UPDATE … WHERE id = ? AND version = ?`, the loser gets `409 CONFLICT`. (2) `latest` is left out of the JSON when there
  is none (`@JsonInclude(NON_NULL)`) instead of `null`: a `@Nullable` record makes springdoc write a `type: null` schema
  (the open follow-up on `AuthorView`), so the generated types stay usable; the frontend reads a missing `latest` as none.
  (3) Name and description are trimmed; a blank description is NULL; the colour is stored in lower case; the slug is
  taken exactly as sent (no trimming or case folding). (4) An edit that changes nothing writes nothing (the version stays)
  and records no audit entry. (5) The `slug` of a `PUT` body is ignored (the record has no such field). (6) The public
  list is not cached by HTTP headers; the admin list answers `no-store`. (7) The actor label of the audit entry is the
  handle read through `MemberDirectory`, the account id when the account is gone. (8, C) The colour is a text field with
  a swatch (no colour picker). (9, C) The name links to `/forum/c/<slug>`, which FRM-03 builds; no "Forum" link is added
  to the public header (not in this spec).
- Hand-overs: (to FRM-03) `ManageCategories.publicView`/`adminView` answer `threadCount 0` and no `latest`: fill both
  from visible threads with one batched query per list, and add `CATEGORY_NOT_EMPTY` to `deleteCategory` and
  `CategoryErrorCode` (with its `errorMessages.ts` line); `CategoryStore.findById` and `WhoCanStart` serve the
  staff-only check. (to CMS-08) `CategoryStore.systemCategory(SystemKey.BLOG_DISCUSSIONS)`, which throws when the row is
  missing (wrapped by the repository's exception translation), so the subscriber ends in a dead letter.
