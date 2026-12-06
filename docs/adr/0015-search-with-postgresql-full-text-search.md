# 0015. Search with PostgreSQL full-text search

- Status: Accepted
- Date: 2026-12-06
- Feature: CMS-09, FRM-11

## Context

The static blog uses Pagefind, built at deploy time. The platform needs search over posts and forum threads that change at
runtime, without a search server. The content is English.

## Decision

- A generated column `search_vector tsvector` on `content.posts` (title weight A, excerpt B, body text C) and on
  `forum.threads` (title A, first post's text B), with a GIN index. The body text is the sanitized HTML reduced to text
  by jsoup at save time (`*_text` column), so the vector never indexes markup.
- Queries with `websearch_to_tsquery('english', :q)`, ranked by `ts_rank_cd`, with `ts_headline` snippets; 2 to 100
  characters; paginated (20).
- `GET /api/v1/public/search?q=&scope=posts|forum|all`; the forum search filters by category and tag and shows solved
  threads first when asked.
- Replies are searched only inside a thread in the MVP (a vector on `forum.replies` is later, FRM-11 notes).

## Consequences

- No extension and no new service; stemming and stop words come from PostgreSQL's English configuration.
- Code identifiers and error strings (gotcha posts) are matched as words, not exactly; the gotcha's `error_text` also gets
  a plain `ILIKE` match.
