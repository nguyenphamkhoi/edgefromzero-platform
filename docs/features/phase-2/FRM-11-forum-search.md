# FRM-11 — Forum search

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ app, frontend) |
| Status | Done |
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

- [x] ADR 0015: title and first post, filter by category, tag, solved; results link to the thread
- [x] `ThreadSearchRequest` (CMS-09) gains `categorySlug`, `tagSlug` and `solved` (`ANY`, `ONLY`, `FIRST`); the facade keeps its name and the endpoint its existing parameters (hand-over from CMS-09)
- [x] Filters combine with AND and with the text query; `category` limits to that category's threads, `tag` to threads carrying that tag, `solved=only` to threads with an accepted answer (`accepted_reply_id IS NOT NULL`) (derived)
- [x] `solved=first` keeps the same matches but orders solved threads before the rest, each group by `ts_rank_cd` then `last_reply_at` desc; this reads the AC's "filter by solved" and ADR 0015's "solved threads first when asked" as the two values (derived)
- [x] An unknown category or tag slug returns `200` with `total: 0` (not `404`, so slugs cannot be probed through a different status) (derived)
- [x] Hidden, pending-approval and deleted threads never match under any filter; threads in any category are searchable by guests, as they are readable (derived)
- [x] Every result links to `/forum/t/<number>/<slug>` and carries category name, tags, reply count, solved flag and a snippet in the segments form of CMS-09 (derived)
- [x] Replies are not searched: a word only in a reply finds no thread (ADR 0015; a vector on `forum.replies` is a later feature) (derived)
- [x] The tag list shown in the filter is the public tag list of FRM-02, the category list the public list of FRM-01; no new list endpoint (derived)
- [x] (hand-over from FRM-02, FRM-07) tags come from `thread_tags`/`tags`, "solved" from FRM-07's accepted answer
- [x] Tests: facade integration tests (each filter alone and combined, `solved` modes with a solved and an unsolved thread of equal rank, unknown slugs, hidden thread excluded, reply-only word, no N+1: tags for the page fetched in one query); endpoint tests for the `400` cases and the parameter pass-through from `app.search`; Vitest for the filter bar (URL state, labels, clearing a filter)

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

Slices A forum (+ the `app` pass-through) and C frontend done. No migration (the prefix `V2026121216` is unused).

- A forum: `ThreadSearchRequest(q, categorySlug, tagSlug, solved)` with the enum `ThreadSearchRequest.Solved`
  (`ANY`, `ONLY`, `FIRST`, d50); `ThreadSearch` keeps its name and answer. `JdbcThreadSearch` appends the filters after
  FRM-03's `VISIBLE` condition in both the page and the count statement, each a fixed fragment with a bound slug:
  `category_id = (SELECT id FROM forum.categories WHERE slug = ?)`, `EXISTS (… thread_tags JOIN tags … slug = ?)`,
  `accepted_reply_id IS NOT NULL` for `ONLY`; `FIRST` puts `(accepted_reply_id IS NOT NULL) DESC` before
  `ts_rank_cd`, `last_reply_at` desc, id. An unknown slug matches nothing (`200`, `total: 0`). The Tags of a page stay
  one query (`ThreadTags.of`, FRM-02).
- A app: `searchSite` gains the optional `category`, `tag`, `solved` (`only|first`, case-insensitive like `scope`),
  passed as `SiteSearch.ForumFilters` to `ThreadSearchRequest`; a blank value counts as absent; any filter with
  `scope=posts` or another `solved` value is `400 VALIDATION_FAILED`. With `scope=all` the filters narrow the forum
  section only.
- Tests: `ThreadSearchIT` (+8: Category alone, Tag alone, `ONLY`, all filters combined with the text, `FIRST` against
  `ANY` with Solved and unsolved Threads of equal rank, unknown Category and Tag slugs, hidden/pending/deleted Threads
  under every filter, a word only in a Reply under filters); `JdbcThreadSearchIT` (1: a filtered page of three tagged
  Threads reads their Tags in one `tagsOf` call, counted on the real store); `SiteSearchIT` (+5: filters pass through
  and leave `posts` untouched, unknown slugs, blank filters with `scope=posts`, a filter with `scope=posts` and bad
  `solved` values are `400`).
- C frontend: `features/search`: `ForumSearchFilters` and `SearchSolved` (aliasing the generated query type),
  `useSiteSearch(…, filters)` sends the set filters with `all` and `forum` and never with `posts` (in the query key
  too); `ForumFilters` (a group "Forum filters": Category, Tag with search, Solved "Any / Only solved / Solved first",
  each with a `<label>` and `aria-label`, "Clear filters" disabled while none is set), lists from FRM-01's
  `useForumCategories` and FRM-02's `useForumTags`; `SearchPage` reads `?category=&tag=&solved=` (an unknown `solved`
  is dropped), keeps them across tabs, new queries and pages, and a change goes back to page 1. The filter bar sits
  above the results in the forum tab and stays mounted while the results reload, so the control keeps focus.
  `ThreadHits` already showed Category, Tags and "Solved". Tests: `SearchPage` (+4: filters from the address sent with
  the forum section and shown in labelled selects, a chosen filter goes into the address with page 1 and the same
  control element, "Clear filters", filters kept out of a `posts` page request; the existing tests answer the
  Category and Tag lists through one routing mock).
- Checks: `./mvnw clean verify -Dmodule=forum` (286 unit, 171 integration), `-Dmodule=app` (69, 48), `spotless:check`,
  `sh scripts/gen-api.sh` (`searchSite` gains the three query parameters); frontend `format:check`, `lint`,
  `typecheck`, `test` (694), `build` with the bundle check green.
- Deviations: (1) No index migration: FRM-02 already has `thread_tags_tag_idx` on `thread_tags (tag_id)`, and the
  primary key `(thread_id, tag_id)` serves the per-Thread `EXISTS`; the spec's `(tag_id, thread_id)` index is not
  added. (2) A blank `category`, `tag` or `solved` counts as absent (so `?solved=` with `scope=posts` is no `400`);
  `solved` is case-insensitive like `scope`. (3) The filters stay in the address when the visitor switches to the Posts
  tab, and the Forum tab's count follows them, so returning to the Forum tab shows the same filtered list. (4) The
  N+1 check counts the calls on a wrapper of the real `TagStore` around a `JdbcThreadSearch` built in the test (no
  mock; Spring's bean is unchanged).
- Integration note (brought onto the forum group after FRM-09, FRM-10, FRM-12 and the newer `feat/phase-2/build`):
  no code change needed. FRM-12's moderation hides a Thread through `status = 'HIDDEN'`, which `VISIBLE` already
  keeps out of the page and the count under every filter, and hiding or deleting the accepted Reply clears
  `accepted_reply_id`, so `solved=only`/`first` never count a hidden answer. `api.ts` regenerated unchanged.
- Follow-ups: none.
