# FRM-01 — Categories

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Planned |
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

- [ ] Admin CRUD (name, slug, description, order, colour, who may start threads: everyone / staff; Q&A mode on or off); system category "Blog discussions" cannot be deleted; `/forum` lists categories with counts and latest activity
- [ ] Name 2–50 characters, slug 2–40 (`[a-z0-9]` runs joined by `-`), description at most 300, colour `#rrggbb`, position 0–9999; each broken rule answers `400 VALIDATION_FAILED` (derived)
- [ ] The slug is fixed at creation (`/forum/c/<slug>` links must keep working); a duplicate slug, also under concurrency, answers `409 CATEGORY_SLUG_TAKEN` through the constraint name `categories_slug_uq` (derived)
- [ ] The migration seeds "Blog discussions" (`system_key BLOG_DISCUSSIONS`, slug `blog-discussions`, `who_can_start STAFF`, not Q&A, fixed id); its name, description, colour and position can be edited, its slug, `whoCanStart` and `qaMode` cannot, and it cannot be deleted: `409 CATEGORY_SYSTEM_PROTECTED` (derived)
- [ ] The public list is readable by guests, in `position` order; the staff endpoints refuse a Member and a staff token without `mfa` (derived)
- [ ] `CategoryStore.systemCategory(BLOG_DISCUSSIONS)` returns the seeded category and fails fast when it is missing (derived; used by CMS-08)
- [ ] Category create, update and delete write audit `category.created`, `category.updated`, `category.deleted` with `before`/`after` of the changed fields (derived)
- [ ] Until FRM-03 exists the public list returns `threadCount: 0` and `latest: null`; (hand-over to FRM-03) FRM-03 fills both from `forum.threads` of status `VISIBLE` only (derived)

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
