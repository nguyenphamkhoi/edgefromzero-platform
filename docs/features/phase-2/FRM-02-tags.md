# FRM-02 — Tags

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Done |
| Depends on | FRM-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-02 |

Slices: A forum · C frontend

## 1. Goal

Moderators keep the list of Tags; a Member who starts or edits a Thread attaches up to three of them; every visitor can
filter Threads by Tag.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/forum/tags` | public | — | `200 [{id, slug, name, threadCount}]` by name; the count is of `VISIBLE` threads | — |
| POST | `/api/v1/admin/forum/tags` | `FORUM_MODERATE` (`mfa: true`) | `{name}` | `201 {tag}` | `400 VALIDATION_FAILED`, `403`, `409 TAG_SLUG_TAKEN` |
| PUT | `/api/v1/admin/forum/tags/{id}` | `FORUM_MODERATE` | `{name}` (the slug stays) | `200 {tag}` | `400`, `403`, `404 TAG_NOT_FOUND`, `409 TAG_SLUG_TAKEN` |
| DELETE | `/api/v1/admin/forum/tags/{id}` | `FORUM_MODERATE` | — | `204` | `403`, `404 TAG_NOT_FOUND` |
| GET | `/api/v1/public/forum/threads?tag=<slug>` | public | the FRM-03 list query plus `tag` | `200` the FRM-03 page | `400 VALIDATION_FAILED`, `404 TAG_NOT_FOUND` |

FRM-03's `POST /api/v1/forum/threads` and `PUT /api/v1/forum/threads/{number}` gain the optional field `tagIds` (at most 3
ids); thread list items and the thread view gain `tags: [{slug, name}]`. Method names: `listTags`, `createTag`, `renameTag`,
`deleteTag`.

## 3. Rules and acceptance criteria

- [x] Moderators manage the tag list; up to 3 tags per thread; filter threads by tag
- [x] Tag name 2–30 characters, plain text, no leading or trailing blanks; the slug is made from the name (lower-case, runs outside `[a-z0-9]` become `-`, trimmed) and never changes on rename; a clash, also under concurrency, answers `409 TAG_SLUG_TAKEN` through `tags_slug_uq` (derived)
- [x] More than 3 `tagIds`, a repeated id or an unknown id answers `400 VALIDATION_FAILED` and the thread is not saved; the limit is checked in the application method (derived)
- [x] Setting tags is part of creating a thread and of editing one, so it follows FRM-03's edit rules (author within 24 h, `FORUM_MODERATE` always); an edit that sends `tagIds` replaces the set, one that omits it keeps it (derived)
- [x] Deleting a tag removes it from every thread (`thread_tags` rows are deleted with it) and leaves the threads unchanged otherwise (derived)
- [x] The tag filter combines with the category filter and with the sort; hidden and pending threads are never counted or listed; the list is paginated and the tags of a page load in one query (derived)
- [x] `GET …/threads?tag=` for an unknown slug answers `404 TAG_NOT_FOUND`; a known tag with no thread answers an empty page (derived)
- [x] Tag create, rename and delete write audit `tag.created`, `tag.renamed` (`before`/`after` name), `tag.deleted` (derived)
- [x] Unit test of the slug rule and the 3-tag limit; integration test of each endpoint (success, validation, forbidden for a Member, not found, slug conflict) (derived)

## 4. Data and events

DATABASE §6: `tags` (`id`, `slug`, `name`, `created_at`; `tags_slug_uq`), `thread_tags` (`thread_id` → `threads` on delete
cascade, `tag_id` → `tags` on delete cascade; primary key (`thread_id`, `tag_id`); index on `tag_id`). The limit of 3 is in
code (DATABASE). Migration `V202612120500__forum_tags.sql`. No event; audit entries as `forum.audit.recorded`.

## 5. Security

`FORUM_MODERATE` on the tag methods (staff, `mfa: true`); attaching tags needs `FORUM_PARTICIPATE` and the data-level rule of
the thread edit (another member's thread answers `404`, a closed window `409 EDIT_WINDOW_CLOSED`). The mute check of FRM-03
applies. Tag names are rendered as text.

## 6. Frontend

Public chunk: tag chips on thread rows and the thread page link to `/forum/tag/<slug>` (`TagThreadsPage`: the thread list of
all categories filtered by that tag, same sort tabs and pager); a tag filter on `/forum/c/<slug>` keeps `?tag=<slug>` in the
URL. `forum-write` chunk: `TagPicker` in the composer (search the list, at most 3 chips, the fourth is disabled with a
hint). Admin chunk: `/admin/forum/tags` (`TagsAdminPage`: add, rename, delete with confirmation) gated by
`<Can perm="FORUM_MODERATE">`. Tests: picker limit, filter link, admin page.

## 7. Result

Slices A (forum) and C (frontend) done.

- A forum: migration `V202612120500__forum_tags.sql` (`tags` with `tags_slug_uq`, `tags_slug_chk`, `tags_name_chk`;
  `thread_tags` with the primary key (`thread_id`, `tag_id`), both foreign keys `ON DELETE CASCADE` and
  `thread_tags_tag_idx`). Package `forum.tag`: domain `Tag` (`create`, `rename` keeps the slug), `TagName` (name and slug
  rules), `TagSelection` (at most 3 ids, none repeated or empty), `TagRejectedException`; application `ManageTags`
  (`listTags`, `createTag`, `renameTag`, `deleteTag`, audit `tag.created`, `tag.renamed`, `tag.deleted`), `ThreadTags`
  (the selection check, `requireKnown` locking the named Tags `FOR KEY SHARE`, the write of a Thread's set, the Tags of a
  page in one query, the filter's slug → id), `TagStore`, `TagView`, `ThreadTag`, `TagErrorCode`; api `TagController`,
  `TagNameRequest`; infrastructure `JdbcTagStore`, `TagConfig` (`tags_slug_uq` → `TAG_SLUG_TAKEN`). FRM-03 extended:
  `StartThreadRequest` and `EditThreadRequest` take `tagIds` (`@Size(max = 3)`, checked again in `ManageThreads`);
  `startThread` attaches them, `editThread` replaces the set when `tagIds` is sent and keeps it when it is absent, after
  the edit right, the window and the version check; `ThreadListItem` and `ThreadView` carry `tags` by name;
  `listThreads` takes `tag` (`ListFilter.tagId`, an `EXISTS` over `thread_tags`) with the category filter and the sort.
- API (operation ids): `listTags`, `createTag`, `renameTag`, `deleteTag`; `startThread`, `editThread` and `listThreads`
  changed. New codes `TAG_NOT_FOUND` (404), `TAG_SLUG_TAKEN` (409); two lines in `errorMessages.ts`; `api.ts`
  regenerated.
- Tests: `TagNameTest` (slug rule, limits, control characters, empty slug), `TagSelectionTest` (the 3-tag limit,
  repeats, empty ids), `TagTest`, `ManageTagsTest` (counts, audit entries, same-name rename, slug clash and lost race,
  not found), `ManageThreadsTest` (+4: attach, four/repeated/unknown ids save nothing, replace/keep/clear, another
  member's thread and the closed window), `ReadThreadsTest` (+3: tag with category and sort, unknown tag, empty tag, tags
  on the page), `TagsIT` (21 cases: constraints, slug conflict through `tags_slug_uq`, public list by name counting
  visible threads only, create/rename/delete with success, validation, forbidden for a Member, MFA required, guest,
  not found, slug conflict, six concurrent creates of one slug, delete cascade leaving the thread's version untouched,
  start and edit with tags, muted member, the `tag` filter with category, sort and a hidden thread). Line coverage:
  `forum.tag.domain` 100 %, `forum.tag.application` 97 %, `forum.thread.application` 100 %.
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=forum` (154 unit,
  61 IT), `spotless:check`, `sh scripts/gen-api.sh`.
- Merge fix: after `feat/phase-2/build` (FRM-04 replies) was merged into this branch, the merge had kept FRM-04's
  `api.ts`, which lacked the Tag types; `sh scripts/gen-api.sh` regenerated it. The backend needed no change: `./mvnw -B
  clean verify -Dmodule=forum` passed after the merge (180 unit, 80 IT, among them `TagsIT` 21, `RepliesIT` 19).
- C frontend: `features/forum`: `useForumTags` (`listTags`, key `forumKeys.tags()`), `useThreads` takes an optional
  `category` and `tag`; `TagChips` (public chunk) on the thread rows and the thread header link to `/forum/tag/<slug>`;
  `TagThreadsPage` at `/forum/tag/:slug` (route group `public`: the threads of every Category with the Tag, the sort
  tabs, the pager, `Tag not found` for `TAG_NOT_FOUND`, no trailing slash); `CategoryPage` gains the "Filter by tag"
  select that keeps `?tag=<slug>` in the address with `sort` and resets the page, and exports its `ThreadRow` for
  `TagThreadsPage`; `TagPicker` (`forum-write` chunk, in `ThreadFields`, so the composer and the edit dialog): a
  searchable multiple select, the other Tags disabled once three are chosen, with the hint under it.
  `threadSchema.tags` (slugs, at most 3), `toTagIds`, `tagPath`, `tagHint`, `MAX_THREAD_TAGS`. `features/admin/tags`:
  `TagsAdminPage` at `/admin/forum/tags` behind `<Can perm="FORUM_MODERATE">` (list with name, slug and thread count;
  `TagDialog` to add or rename with a slug preview; delete with confirmation), `useCreateTag`, `useRenameTag`,
  `useDeleteTag`, `tagSchema`, `slugOf`; the "Forum tags" admin menu item (`FORUM_MODERATE`).
- Frontend tests: `ThreadTags.test.tsx` (picker limit: the fourth Tag disabled with the hint and three ids sent; the edit
  dialog starts with the thread's Tags and sends the new set; the chip on the thread page links to the tag page),
  `TagThreadsPage.test.tsx` (list by tag with the sort tabs, `TAG_NOT_FOUND`, the category's tag filter keeps `?tag=`
  in the address and in the request, row chips link), `TagsAdminPage.test.tsx` (list, no permission, field error,
  create with the slug preview, rename refused with `TAG_SLUG_TAKEN`, delete after confirmation), `schemas.test.ts`
  (`tagSchema`, `slugOf`). `CategoryPage.test.tsx` and `ThreadPage.test.tsx` answer the Tag list in their mocks.
- Verified 2026-12-11 (Linux, Node 22): `corepack pnpm install --frozen-lockfile`, `format:check`, `lint`,
  `typecheck`, `test` (79 files, 464 tests), `build` with the bundle check (the public chunk reaches no admin or editor
  code).
- Integration note (cherry-pick onto the forum group branch after FRM-10, FRM-05, CMS-09 and the lead's merge):
  `ManageThreads` keeps the Mention step (FRM-05) and Auto-watch (FRM-10) and attaches the Tags before them in the same
  transaction; `ManageThreadsTest` keeps the Mention cases with the new `tagIds` argument. CMS-09's search now carries
  the feature's field: `forum.facade.ThreadSearch.ThreadHit` gains `tags` (`ThreadHitTag` slug and name, loaded for the
  page's hits in one query through `ThreadTags`), `SiteSearchResult.SearchThreadHit` gains `tags`
  (`SearchThreadTag`), and the search page's forum hits show `TagChips`; tests `ThreadSearchIT` (+1: a hit's Tags by
  name, none for an untagged Thread) and `SearchPage.test.tsx` (the chip links to the tag page). The Tag counts and the
  `tag` filter read visible, not deleted Threads only, as every other public read. `api.ts` regenerated. Verified
  2026-12-11: `./mvnw -B clean verify -Dmodule=forum`, `SiteSearchIT`, `OpenApiDocumentIT`, `spotless:check`;
  frontend `format:check`, `lint`, `typecheck`, `test` (121 files, 690 tests), `build` with the bundle check.
- Deviations: (1) `tags` carries the standard columns `updated_at`, `created_by`, `updated_by` besides the spec's `id`,
  `slug`, `name`, `created_at` (DATABASE §2.2, group S); no `version`, as the spec's rename sends none. `thread_tags` has
  `created_at` (join tables, DATABASE §2.2). (2) A name is trimmed and its runs of white space made one space; a name
  with a control character or without a letter or digit of `[a-z0-9]` (whose slug would be empty) is
  `400 VALIDATION_FAILED`; the slug is cut to 30 characters. (3) A rename to a name whose slug another Tag holds is
  `409 TAG_SLUG_TAKEN` (checked in code; the slug of the renamed Tag does not change), so two Tags never read alike; a
  rename to the same name writes nothing and records no audit entry. (4) Create and rename answer the Tag as in the
  list (`{id, slug, name, threadCount}`). (5) An empty or blank `tag` parameter means no filter, like `category`.
  (6) `tagIds: []` on an edit removes every Tag; `null` or absent keeps them. (7) A repeated, empty or unknown id and
  more than 3 ids are refused before anything is written; the unknown-id check runs after the Mute, Category and edit
  checks. (8) Frontend: the form keeps the chosen Tags by slug (a thread carries `{slug, name}`, no id) and
  `toTagIds` maps them to ids from the Tag list on submit; a slug no longer on the list is dropped. A new thread sends
  `tagIds` only when a Tag is chosen; an edit always sends `tagIds` (replacing the set) once the Tag list has loaded,
  and omits it (keeping the set) otherwise. (9) The admin page reads the public `listTags` (the spec has no admin list
  endpoint). (10) The Tag page's title is "Tag: <name>"; the category filter's empty list says "No threads with this
  tag.".
