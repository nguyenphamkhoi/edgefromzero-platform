# FRM-11 — Forum search

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ app, frontend) |
| Status | Planned |
| Depends on | CMS-09, FRM-02, FRM-07 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-11 |

Slices: A forum · C frontend

## 1. Goal

A visitor narrows forum search results by category, tag and solved state, and each result links to its thread.

## 2. API

No new endpoint: CMS-09's `GET /api/v1/public/search` (`searchSite`) gains optional parameters, used with `scope=forum` or
`all` (they filter the forum section only).

| Method | Path | Access | Request (added) | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/search` | public | `category` (category slug), `tag` (tag slug), `solved` = `only` or `first` | as CMS-09; each thread item gains `tags: [{slug, name}]` | `400 VALIDATION_FAILED` (a filter with `scope=posts`, or a `solved` value other than `only`/`first`) |

## 3. Rules and acceptance criteria

- [ ] ADR 0015: title and first post, filter by category, tag, solved; results link to the thread
- [ ] `ThreadSearchRequest` (CMS-09) gains `categorySlug`, `tagSlug` and `solved` (`ANY`, `ONLY`, `FIRST`); the facade keeps its name and the endpoint its existing parameters (hand-over from CMS-09)
- [ ] Filters combine with AND and with the text query; `category` limits to that category's threads, `tag` to threads carrying that tag, `solved=only` to threads with an accepted answer (`accepted_reply_id IS NOT NULL`) (derived)
- [ ] `solved=first` keeps the same matches but orders solved threads before the rest, each group by `ts_rank_cd` then `last_reply_at` desc; this reads the AC's "filter by solved" and ADR 0015's "solved threads first when asked" as the two values (derived)
- [ ] An unknown category or tag slug returns `200` with `total: 0` (not `404`, so slugs cannot be probed through a different status) (derived)
- [ ] Hidden, pending-approval and deleted threads never match under any filter; threads in any category are searchable by guests, as they are readable (derived)
- [ ] Every result links to `/forum/t/<number>/<slug>` and carries category name, tags, reply count, solved flag and a snippet in the segments form of CMS-09 (derived)
- [ ] Replies are not searched: a word only in a reply finds no thread (ADR 0015; a vector on `forum.replies` is a later feature) (derived)
- [ ] The tag list shown in the filter is the public tag list of FRM-02, the category list the public list of FRM-01; no new list endpoint (derived)
- [ ] (hand-over from FRM-02, FRM-07) tags come from `thread_tags`/`tags`, "solved" from FRM-07's accepted answer
- [ ] Tests: facade integration tests (each filter alone and combined, `solved` modes with a solved and an unsolved thread of equal rank, unknown slugs, hidden thread excluded, reply-only word, no N+1: tags for the page fetched in one query); endpoint tests for the `400` cases and the parameter pass-through from `app.search`; Vitest for the filter bar (URL state, labels, clearing a filter)

## 4. Data and events

Schema `forum`: reads `threads`, `categories`, `thread_tags`, `tags`, `replies` (count). No migration expected (prefix
`V2026121216` unused): the vector index is FRM-03's; if the filtered query needs it, an index `thread_tags_tag_idx` on
`thread_tags (tag_id, thread_id)` is added as `forum/V202612121600__forum_thread_tags_tag_index.sql` unless FRM-02 has it. No
event. The `app.search` controller passes the three parameters through unchanged to `ThreadSearch` (the only change in `app`).

## 5. Security

Public and read-only like CMS-09; filters are bound parameters. Visibility rules (visible, not deleted) apply before any
filter, so no filter can reveal hidden content. No personal data in results.

## 6. Frontend

`public` chunk, `features/search`: `ForumFilters` in the forum tab of `/search/`: a category select, a tag select and a
"Solved" select (Any, Only solved, Solved first), values in the URL (`?q=&tab=forum&category=&tag=&solved=`), a "Clear
filters" button, labels on every control, results re-fetched on change with the focus kept. Results show category, tags and a
"Solved" badge. No admin or editor import.

## 7. Result
