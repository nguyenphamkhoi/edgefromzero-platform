# CMS-09 — Search

| | |
|---|---|
| Phase | 2 — Community |
| Module | content + forum + app (+ frontend) |
| Status | Done |
| Depends on | CMS-12, FRM-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-09 |

Slices: A content (`PostSearch`) · B forum (`ThreadSearch`) · A app (search endpoint) · C frontend

## 1. Goal

A visitor searches published posts and forum threads at `/search/?q=`, with ranked results and highlighted snippets; a
pasted error message finds its Gotcha.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/search` (`searchSite`) | public | `q` (2–100 characters after trimming), `scope` = `posts`, `forum` or `all` (default `all`), `page` (from 0), `size` (1–100, default 20) | `200 {q, posts?: {items: [{slug, displayTitle, kind, excerpt, publishedAt, snippet}], total}, threads?: {items: [{number, slug, title, categorySlug, categoryName, replyCount, solved, lastReplyAt, snippet}], total}}`; `snippet` is `[{text, match}]` segments | `400 VALIDATION_FAILED` (short or long `q`, bad `scope`, bad paging) |

`scope=all` returns the best `size` of each section and ignores `page`; `posts` and `forum` page their own section. The
combined endpoint lives in `app.search` (plan decision 24) and calls two facades; each module runs its own SQL.

## 3. Rules and acceptance criteria

- [x] ADR 0015: `/search/?q=` over posts (and forum threads, tab), ranked, with highlighted snippets; drafts never match
- [x] `content.facade.PostSearch.search(query, page, size)`: published posts only (`status = 'PUBLISHED'`), `search_vector @@ websearch_to_tsquery('english', :q)` (title A, excerpt B, `body_text` C), ordered by `ts_rank_cd` desc, then `published_at` desc, then id (derived)
- [x] A gotcha whose `error_text` contains the query (`ILIKE`, with `%`, `_` and `\` escaped) is also a hit and ranks above vector-only hits, so a pasted error message finds it first (derived, ADR 0015)
- [x] `forum.facade.ThreadSearch.search(request, page, size)` (request record `ThreadSearchRequest(q)`, which FRM-11 extends): title and first post (`threads.search_vector`), `status = 'VISIBLE'` and not deleted only; hidden, pending and deleted threads never match; replies are not searched (derived)
- [x] Snippets come from `ts_headline` over `body_text` (posts) or `first_body_text` (threads) with two control characters as markers; the facade strips those characters from the text first, splits the output into `{text, match}` segments, and no HTML is ever returned, so the page renders it as plain text with `<mark>` around matches (derived, CODING_RULES: other text is plain text)
- [x] A word only in a Draft, Scheduled or Unpublished post, or only in a hidden thread, finds nothing; a post that is unpublished leaves the results at the next query (derived, plan §6 step 5)
- [x] `q` containing tsquery operators or quotes never raises a `500` (`websearch_to_tsquery` input), and an empty result is `200` with `total: 0` (derived)
- [x] `q` is not written to the log; the endpoint is covered by the general request limiter (OPS-05) and needs no new budget (derived)
- [x] (hand-over to FRM-11) `ThreadSearch` and `ThreadSearchRequest` are the extension point: FRM-11 adds filters without changing the facade's name or the endpoint's existing parameters
- [x] Tests: facade integration tests per module (rank order, error-text hit first, stemming "reading" finds "read", draft and hidden excluded, injection-looking `q`, snippet segments with a `<script>` in the body stay text); endpoint tests per scope (success, validation errors for `q`, `scope` and paging, empty result; no forbidden case, the endpoint is public); frontend tests for tabs, highlights and states

## 4. Data and events

Schema `content`: reads `posts` (`search_vector` generated, weights A/B/C, GIN index from CMS-01 per decision 3). Schema
`forum`: reads `threads`, `categories`, `replies` (reply count only). Migration `content/V202612120800__content_posts_search_index.sql`
(prefix `V2026121208`) adds the generated column and `posts_search_idx` (GIN) only if CMS-01 did not; no forum migration
(FRM-03 owns `threads.search_vector`). No event.

## 5. Security

Public, read-only, published and visible data only (CODING_RULES content rules). No raw HTML in any answer. Parameters are
bound, never concatenated; the `ILIKE` pattern is escaped. No personal data in the response.

## 6. Frontend

`public` chunk, `features/search`: `SearchPage` at `/search/` with a search form (`q` in the URL, `?q=&tab=posts|forum`),
two tabs "Posts (n)" and "Forum (n)" (ARIA tabs, arrow keys), result cards with `<mark>` highlights built from segments,
"No results" and "Type at least 2 characters" states, a `Pager` per tab; the page title "Search". A header search link goes
to `/search/`. Tab content for the forum is a plain list here; FRM-11 adds its filters. No admin or editor import.

## 7. Result

Slices A content, B forum, A app and C frontend done.

- Shared: `common.search.SnippetSegment(text, match)` and `Snippets` (the two marker characters U+0001/U+0002, the
  `ts_headline` options `MaxWords=35, MinWords=15, ShortWord=3, MaxFragments=2`, `split` into merged, non-empty
  segments). No migration: CMS-01 built `posts.search_vector` and `posts_search_idx`, FRM-03 `threads.search_vector`
  and `threads_search_idx`, so the prefix `V2026121208` is unused.
- A content: `content.facade.PostSearch` (`search(query, page, size)` → `PostHits(items, total)`, `PostHit` with slug,
  display title, kind, excerpt, `publishedAt`, snippet) implemented by `post.infrastructure.JdbcPostSearch`: one page
  query (`websearch_to_tsquery` once in a CTE; `ts_headline` over `translate(body_text, markers, '')` only for the
  page's rows) and one count; order Error-text hit (`error_text ILIKE '%q%' ESCAPE '\'`, `\`, `%`, `_` escaped) first,
  then `ts_rank_cd`, `published_at` desc, id; `status = 'PUBLISHED'` in both statements.
- B forum: `forum.facade.ThreadSearch` (`search(ThreadSearchRequest, page, size)` → `ThreadHits(items, total)`,
  `ThreadHit` with number, slug, title, Category slug and name, reply count, solved, `lastReplyAt`, snippet),
  `ThreadSearchRequest(q)` for FRM-11 to extend; `thread.infrastructure.JdbcThreadSearch` with FRM-03's `VISIBLE`
  condition (visible, not deleted), order `ts_rank_cd`, `last_reply_at` desc, id; snippet over `first_body_text`;
  Replies are not read (`reply_count` is the Thread's column).
- A app: `app.search.SearchController` (`GET /api/v1/public/search`, `searchSite`, public through `/api/v1/public/**`,
  the general request limiter) and `SiteSearch` (trims `q`, 2–100 code points, `scope` `posts|forum|all` default
  `all`, `page` ≥ 0, `size` 1–100 default 20, all `400 VALIDATION_FAILED`; `all` asks page 0 of both facades), mapping
  by hand into `SiteSearchResult {q, posts?, threads?}` (`SearchPostSection`, `SearchThreadSection`, `SearchPostHit`,
  `SearchThreadHit`; a section left out by the scope is absent from the JSON). `q` is in no log line or error detail.
- Tests: `SnippetsTest` (5); `PostSearchIT` (9: title before body then newest, Gotcha Error text first by word and by
  the pasted message, `%_` matched literally, "reading" finds "read", Draft/In review/Scheduled/Unpublished and a Draft
  gotcha find nothing, an unpublished Post leaves the next query, operators and quotes and stop words only answer,
  `<script>` and marker characters in the body give plain-text segments, paging with the same total); `ThreadSearchIT`
  (8: rank order, every field of a solved hit, hidden/pending/deleted never match, a word only in a Reply finds
  nothing, stemming, operators, snippet, paging); `SiteSearchIT` (9: `all` without a token with both sections, `all`
  ignores `page`, `posts` pages and leaves `threads` out, `forum` leaves `posts` out, empty result `200` with
  `total: 0`, operators, `400` for short/long/missing `q`, bad `scope`, `page=-1`, `size=0`, `size=101`).
- C frontend: `features/search` (`types.ts` aliases, `useSiteSearch` with `searchKeys`, zod `searchSchema`, `Snippet`
  with `<mark>` per matching segment, `PostHits`, `ThreadHits`, `SearchPage`): `?q=&tab=forum&page=`, the first page
  of both tabs and both counts from one `scope=all` request, a later page from the tab's scope; antd `Tabs` "Posts (n)"
  and "Forum (n)" (ARIA tabs, arrow keys), the blog's `Pager`, "No results", "Type at least 2 characters to search."
  (no request), the error alert, title "Search"; route `search` behind `TrailingSlashRoute` in the public group; a
  "Search" link in the public header. Tests: `SearchPage` (8), `PublicLayout` (+1), `router.posts` (+1 address).
- Checks: `./mvnw clean verify -Dmodule=common` (171 unit, 38 integration), `-Dmodule=content` (259, 162),
  `-Dmodule=forum` (174, 86), `-Dmodule=app` (36, 24), `spotless:check`, `gen-api.sh`; frontend `format:check`,
  `lint`, `typecheck`, `test` (585), `build` with the bundle check green.
- Deviations: (1) The facades are implemented in each module's `infrastructure` next to `JdbcPostDirectory` and
  `JdbcThreadDirectory` (no application service, no transaction: two read statements; a page and its total may differ
  by a concurrent publication). (2) The snippet splitting lives in `common.search`, shared by both modules and `app`,
  as text handling without business rules. (3) PostgreSQL's parser drops tag-like tokens (`<script>`) from
  `ts_headline`'s output; the segments are plain text either way. (4) `ts_rank_cd` without length normalization (the
  ADR names none), so equal single-word hits fall back to the newest. (5) The answer has no top-level `page`/`size`
  (the spec's shape); the page knows both from its address. (6) A query of stop words only finds nothing
  (`websearch_to_tsquery` is empty), unless it is in a Gotcha's Error text.
