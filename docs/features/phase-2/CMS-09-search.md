# CMS-09 — Search

| | |
|---|---|
| Phase | 2 — Community |
| Module | content + forum + app (+ frontend) |
| Status | Planned |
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

- [ ] ADR 0015: `/search/?q=` over posts (and forum threads, tab), ranked, with highlighted snippets; drafts never match
- [ ] `content.facade.PostSearch.search(query, page, size)`: published posts only (`status = 'PUBLISHED'`), `search_vector @@ websearch_to_tsquery('english', :q)` (title A, excerpt B, `body_text` C), ordered by `ts_rank_cd` desc, then `published_at` desc, then id (derived)
- [ ] A gotcha whose `error_text` contains the query (`ILIKE`, with `%`, `_` and `\` escaped) is also a hit and ranks above vector-only hits, so a pasted error message finds it first (derived, ADR 0015)
- [ ] `forum.facade.ThreadSearch.search(request, page, size)` (request record `ThreadSearchRequest(q)`, which FRM-11 extends): title and first post (`threads.search_vector`), `status = 'VISIBLE'` and not deleted only; hidden, pending and deleted threads never match; replies are not searched (derived)
- [ ] Snippets come from `ts_headline` over `body_text` (posts) or `first_body_text` (threads) with two control characters as markers; the facade strips those characters from the text first, splits the output into `{text, match}` segments, and no HTML is ever returned, so the page renders it as plain text with `<mark>` around matches (derived, CODING_RULES: other text is plain text)
- [ ] A word only in a Draft, Scheduled or Unpublished post, or only in a hidden thread, finds nothing; a post that is unpublished leaves the results at the next query (derived, plan §6 step 5)
- [ ] `q` containing tsquery operators or quotes never raises a `500` (`websearch_to_tsquery` input), and an empty result is `200` with `total: 0` (derived)
- [ ] `q` is not written to the log; the endpoint is covered by the general request limiter (OPS-05) and needs no new budget (derived)
- [ ] (hand-over to FRM-11) `ThreadSearch` and `ThreadSearchRequest` are the extension point: FRM-11 adds filters without changing the facade's name or the endpoint's existing parameters
- [ ] Tests: facade integration tests per module (rank order, error-text hit first, stemming "reading" finds "read", draft and hidden excluded, injection-looking `q`, snippet segments with a `<script>` in the body stay text); endpoint tests per scope (success, validation errors for `q`, `scope` and paging, empty result; no forbidden case, the endpoint is public); frontend tests for tabs, highlights and states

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
