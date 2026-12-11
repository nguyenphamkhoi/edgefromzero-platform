# CMS-06 — Slugs and redirects

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Done |
| Depends on | CMS-02, CMS-12 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-06 |

Slices: A content · C frontend

## 1. Goal

A Post's Slug is frozen at its first publication. An Administrator changes it afterwards only together with a Redirect, and
manages the Redirect table; old addresses answer `301`.

## 2. API

`mfa: true` on every call. Controller methods: `changePostSlug`, `searchRedirects`, `createRedirect`, `updateRedirect`,
`deleteRedirect`.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| PUT | `/api/v1/admin/posts/{id}/slug` | `REDIRECT_MANAGE` | `{newSlug, version}` | `200` post of CMS-01 | `400 VALIDATION_FAILED`, `403`, `404`, `409 SLUG_NOT_FROZEN`, `409 SLUG_TAKEN`, `409 REDIRECT_LOOP`, `409 REDIRECT_EXISTS`, `409 POST_VERSION_CONFLICT` |
| GET | `/api/v1/admin/redirects` | `REDIRECT_MANAGE` | `q?` (contains, in either path), `page`, `size` (≤ 100, default 25) | `200 {items: [{id, fromPath, toPath, statusCode, hits, lastHitAt, createdAt}], page, size, total}` | `400 VALIDATION_FAILED`, `403` |
| POST | `/api/v1/admin/redirects` | `REDIRECT_MANAGE` | `{fromPath, toPath}` | `201` redirect | `400 VALIDATION_FAILED`, `403`, `409 REDIRECT_EXISTS`, `409 REDIRECT_LOOP`, `409 REDIRECT_FROM_IN_USE` |
| PUT | `/api/v1/admin/redirects/{id}` | `REDIRECT_MANAGE` | `{toPath}` | `200` redirect | `400`, `403`, `404`, `409 REDIRECT_LOOP` |
| DELETE | `/api/v1/admin/redirects/{id}` | `REDIRECT_MANAGE` | — | `204` | `403`, `404` |

Public behaviour (CMS-12's `GET /api/v1/public/posts/{slug}`): an unknown slug that has a redirect `/posts/<slug>/` answers
`301` with `Location: /api/v1/public/posts/<new slug>`.

## 3. Rules and acceptance criteria

- [x] Slug from the title until the first publication, frozen after; an Administrator may change a published slug only by creating a redirect (old → new) in the same action; redirect table managed in admin (`/admin/redirects`); the OG/HTML route and the API answer 301 for an old slug; loops refused
- [x] (hand-over from CMS-02) `slug_frozen` is true after the first publication: editing the title of a frozen post (also after unpublish and a second publication) never changes the slug; before it, the slug still follows the title (CMS-01)
- [x] Slug change: only for a post with `slug_frozen`; `newSlug` matches `[a-z0-9]+(-[a-z0-9]+)*`, ≤ 80; the post update, the new redirect `/posts/<old>/` → `/posts/<new>/`, the collapse and the event are one transaction; an unfrozen post is `409 SLUG_NOT_FROZEN`, a slug held by another post `409 SLUG_TAKEN` (derived)
- [x] Chains never exceed one hop: when a slug changes, every redirect that pointed to the old path is rewritten to the new path; a redirect whose target is itself a redirect source is stored pointing to the final target (derived)
- [x] Loops refused: `from = to`, or following the targets from `to` reaches `from`; changing a slug back to a path that is the source of a redirect to this post → `409 REDIRECT_LOOP`; the source of a redirect to another post → `409 REDIRECT_EXISTS` (delete it first) (derived)
- [x] Redirect paths are internal post paths only, `/posts/<slug>/` (≤ 100 characters), the `to` slug must exist as a post, `from` must not be a slug that a post holds now (`409 REDIRECT_FROM_IN_USE`); no absolute URLs, so no open redirect (derived)
- [x] The public API answers `301` for an old slug and counts `hits` and `last_hit_at` there; `content.facade.PostDirectory.resolveRedirect(path)` (path with or without trailing slash → final target path, read-only, no count) serves OPS-12 (derived)
- [x] A new post whose title yields an old slug that still has a redirect gets the `-2` suffix: `SlugGenerator` treats redirect sources as taken (derived)
- [x] Audit in the transaction: `post.slug-changed` (target `post`, `before`/`after` slug), `redirect.created`, `redirect.updated`, `redirect.deleted` (derived)
- [x] Event `content.post.slug-changed` v1 `{postId, oldSlug, newSlug}` is in the outbox of the same transaction (derived; CMS-08 subscribes)
- [x] Tests: each endpoint's five cases (forbidden: Author and Moderator; ADMIN with `mfa: false`), the e2e path of the plan (slug change, old path `301`, change back → `REDIRECT_LOOP`), collapse of a three-step rename, concurrent slug changes (one wins) (derived)

## 4. Data and events

Migration `backend/src/main/resources/db/migration/content/V202612111700__content_redirects.sql`: `content.redirects` (S: `from_path`
≤ 100, `to_path` ≤ 100, `status_code` with `redirects_status_chk` (301), `hits BIGINT` default 0, `last_hit_at`;
`redirects_from_uq`; index on `to_path` for the collapse). Events published: `content.post.slug-changed` (ARCHITECTURE §6.4).
Gives: (to OPS-12) `PostDirectory.resolveRedirect(path)`; (to CMS-08) the event. Facade stays read-only: only the public API's
application service writes `hits`.

## 5. Security

`REDIRECT_MANAGE` (Administrator) with `mfa: true` on every method; redirect targets are paths of this site only; every
change is audited with the old and new values. No personal data.

## 6. Frontend

`admin` chunk, menu "Redirects" behind `<Can perm="REDIRECT_MANAGE">`: `/admin/redirects` (`RedirectsPage`: search, paged
table with hits and last hit, dialogs to add, change the target and delete with confirmation, `409` messages). In
`PostEditorPage`, for a post with `slugFrozen`, a "Change address" dialog (shows the old and new path and says a redirect is
created). The public post page (CMS-12) replaces the browser URL when the returned `slug` differs from the route's.

## 7. Result

Slices A (content) and C (frontend) done.

- A content: migration `V202612111700__content_redirects.sql` (`content.redirects` with the path checks, `redirects_from_uq`,
  `redirects_no_loop_chk`, `redirects_status_chk`, `redirects_to_path_idx`, `redirects_created_at_idx`). Package
  `content.redirect`: domain `RedirectPath` (only `/posts/<slug>/`, ≤ 100, read with or without the trailing slash, so no
  absolute URL or other path can be stored) and `Redirect` (`create` refuses `from = to`, `finalTarget` follows the chain
  and refuses a loop, `retarget`); application `ManageRedirects` (`searchRedirects`, `createRedirect`, `updateRedirect`,
  `deleteRedirect`, all `REDIRECT_MANAGE`), `FollowRedirects` (the public `301`, counts `hits`/`last_hit_at`),
  `RedirectAudit` (`redirect.created|updated|deleted` as `content.audit.recorded`), `RedirectErrorCode`
  (`SLUG_NOT_FROZEN`, `REDIRECT_LOOP`, `REDIRECT_EXISTS`, `REDIRECT_FROM_IN_USE`); `JdbcRedirectStore`, the unique
  constraint `redirects_from_uq` translated to `409 REDIRECT_EXISTS`; `RedirectController`. In `post`: `Post.changeSlug`
  (frozen only), `PostSlugs.changePostSlug` (the post's conditional update first, then the collapse
  `retargetAll(old, new)`, the new Redirect, the event `content.post.slug-changed` v1 and the audit entries
  `post.slug-changed` `{slug}` before/after and `redirect.created`, one transaction), `PostStore.slugUnavailable` (a
  Redirect source counts as taken, so a new post gets `-2`), `PostDirectory.resolveRedirect(path)` (read-only, only to a
  Published post), `PublicPostController.viewPublicPost` answers `301` with `Location: /api/v1/public/posts/<new slug>`
  for an unknown slug whose path redirects to a Published post (a Draft target stays `404` and counts nothing).
  Tests: `RedirectPathTest` (5), `RedirectTest` (9), `PostSlugChangeTest` (3), `ManageRedirectsTest` (18),
  `PostSlugsTest` (8), `ManagePostsTest` (+1), `RedirectsIT` (24: every endpoint's five cases with Author, Moderator and
  an ADMIN token with `mfa: false` forbidden, the e2e path slug change → old path `301` with the hit counted → change back
  `REDIRECT_LOOP`, the three-step rename collapse, two concurrent changes of one post (one `200`, one
  `409 POST_VERSION_CONFLICT`), the outbox row and audit entries, the frozen slug across unpublish and a second
  publication, the `-2` suffix, `resolveRedirect` with and without the slash counting nothing).
- C frontend: `features/admin/redirects` (`useRedirects`, `useCreateRedirect`, `useUpdateRedirect`, `useDeleteRedirect`,
  `useChangePostSlug` with the key factory `redirectsKeys`; zod schemas that add the trailing slash; `RedirectDialog`,
  `ChangeAddressButton` with the "Change address" dialog showing the old and new path, `RedirectsPage` at
  `/admin/redirects` with search, paging (25), hits, last hit, add, change target and delete with confirmation); menu
  item "Redirects" behind `REDIRECT_MANAGE`; the editor shows "Change address" next to the address of a post with
  `slugFrozen`; `features/blog/useCanonicalSlug` (two lines in `PostPage`) replaces the browser address with the
  returned `slug` (query and hash kept) and seeds its query. Four lines in `errorMessages.ts`. Tests: schemas (5),
  `RedirectsPage` (7), `ChangeAddressButton` (5), `useCanonicalSlug` (3).
- Deviations: the Redirect target must be a post of any status (a Draft's address may be a target), but the public `301`
  and `resolveRedirect` follow only a Redirect to a Published post, so a Draft slug never leaks; `updateRedirect` with
  an unchanged final target records no audit entry; `createRedirect` also collapses Redirects that pointed to the new
  source (one hop); `post.slug-changed` also records `redirectsRewritten` in `after`. The OG/HTML route's `301` is
  OPS-12's, through `resolveRedirect`.
- Docs to apply (orchestrator; a shared row): ARCHITECTURE §6.4 `<module>.audit.recorded` gains "CMS-06 adds
  `post.slug-changed` (actor = the Administrator, target `post`/id, `before {slug}`, `after {slug, redirectsRewritten}`)
  and `redirect.created`, `redirect.updated`, `redirect.deleted` as `content.audit.recorded` (target `redirect`/id,
  `fromPath`/`toPath` before and after)". DATABASE `redirects` row updated.
- Checks: `./mvnw clean verify -Dmodule=content` (173 unit, 110 integration tests), `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (530), `build` with the bundle check green.
