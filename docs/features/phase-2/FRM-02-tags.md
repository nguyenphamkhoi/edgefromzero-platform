# FRM-02 — Tags

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Planned |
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

- [ ] Moderators manage the tag list; up to 3 tags per thread; filter threads by tag
- [ ] Tag name 2–30 characters, plain text, no leading or trailing blanks; the slug is made from the name (lower-case, runs outside `[a-z0-9]` become `-`, trimmed) and never changes on rename; a clash, also under concurrency, answers `409 TAG_SLUG_TAKEN` through `tags_slug_uq` (derived)
- [ ] More than 3 `tagIds`, a repeated id or an unknown id answers `400 VALIDATION_FAILED` and the thread is not saved; the limit is checked in the application method (derived)
- [ ] Setting tags is part of creating a thread and of editing one, so it follows FRM-03's edit rules (author within 24 h, `FORUM_MODERATE` always); an edit that sends `tagIds` replaces the set, one that omits it keeps it (derived)
- [ ] Deleting a tag removes it from every thread (`thread_tags` rows are deleted with it) and leaves the threads unchanged otherwise (derived)
- [ ] The tag filter combines with the category filter and with the sort; hidden and pending threads are never counted or listed; the list is paginated and the tags of a page load in one query (derived)
- [ ] `GET …/threads?tag=` for an unknown slug answers `404 TAG_NOT_FOUND`; a known tag with no thread answers an empty page (derived)
- [ ] Tag create, rename and delete write audit `tag.created`, `tag.renamed` (`before`/`after` name), `tag.deleted` (derived)
- [ ] Unit test of the slug rule and the 3-tag limit; integration test of each endpoint (success, validation, forbidden for a Member, not found, slug conflict) (derived)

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
