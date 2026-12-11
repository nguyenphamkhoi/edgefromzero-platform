# CMS-05 — Topics and kinds

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Planned |
| Depends on | CMS-12 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-05 |

Slices: A content · C frontend

## 1. Goal

A reader browses the published posts of one Topic at `/topics/<slug>/`, reads the Gotchas list where every entry is titled
with its Error text, and pages through `/posts/`; Topic links appear on every post.

## 2. API

Both endpoints are public, read published posts only and answer a page `{items, page, size, total}` (`page` from 0,
`size` 1–100, default 20), newest `published_at` first.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/topics/{slug}/posts` (`listTopicPosts`) | public | `page`, `size` | `200 {topic: {slug, name}, items: [PostSummary], page, size, total}` | `404 NOT_FOUND` (no such Topic, or none of its posts is published), `400 VALIDATION_FAILED` (bad paging) |
| GET | `/api/v1/public/gotchas` (`listGotchas`) | public | `page`, `size` | `200 {items: [{slug, errorText, excerpt, publishedAt}], page, size, total}` | `400 VALIDATION_FAILED` |

`PostSummary` is CMS-12's record (it carries `displayTitle`). `GET /api/v1/public/posts` (the `/posts/` list) is CMS-12's.

## 3. Rules and acceptance criteria

- [ ] Topics (slug from the name, the old blog's `topicSlug` rule); `/topics/<slug>/`; `/gotchas/` lists gotcha posts titled with their error text; `/posts/` paginated
- [ ] The slug rule is one pure function `TopicSlug.of(name)` in the content domain: lower-case, every run of characters outside `[a-z0-9]` becomes `-`, leading and trailing `-` removed; unit-tested against the old blog's `topicSlug` on its real topics (for example "Risk Management" → `risk-management`) (derived)
- [ ] A name whose slug is empty ("???") is refused with `400 VALIDATION_FAILED`; two names with one slug share one Topic, the first name is kept (derived; the find-or-create is CMS-01's, this feature tests it through the public page)
- [ ] A Topic page lists only published posts; a Topic whose posts are all Drafts, Scheduled or Unpublished answers `404`, so a Draft's topic name never leaks (derived)
- [ ] A gotcha entry shows `errorText` verbatim as its title (never the post title) and links to `/posts/<slug>/`; only `kind = 'gotcha'` posts appear; `errorText` is rendered as plain text in a code element (derived)
- [ ] A post's `displayTitle` is the Error text for a gotcha and the title for other kinds, in every list (`/posts/`, Topic, series, search) (derived)
- [ ] Every post page shows its Topics as links to `/topics/<slug>/`; the public post answer carries `topics: [{slug, name}]` (add the slugs if CMS-12 returned names only) (derived)
- [ ] (hand-over from CMS-12) `/posts/`, Topic and Gotchas pages share one `PostList` and one `Pager`; the paging contract above (page from 0, size ≤ 100, `400` otherwise) is tested on all three endpoints
- [ ] (hand-over from CMS-01) the `topics` and `post_topics` tables and the find-or-create exist; this feature adds no write path
- [ ] Tests: unit `TopicSlugTest`; integration: Topic page with published, Draft and Unpublished posts, unknown Topic `404`, paging bounds, gotcha list with a gotcha and an article, no query runs per row (one fetch for the page's topics and one for authors)

## 4. Data and events

Schema `content`: reads `posts`, `topics`, `post_topics`. Migration `V202612112100__content_post_topics_topic_index.sql`
(prefix `V2026121121`): `CREATE INDEX IF NOT EXISTS post_topics_topic_idx ON content.post_topics (topic_id, post_id)` and the
partial index `posts_gotcha_idx ON content.posts (published_at DESC) WHERE kind = 'gotcha' AND status = 'PUBLISHED'`, skipped
when CMS-01 already built them. No event.

## 5. Security

Public reads of published posts only (CODING_RULES content rules); no personal data, no write. The Topic name and error
text are plain text. The general request limiter applies.

## 6. Frontend

`public` chunk, in `features/blog`: `TopicPage` (`/topics/<slug>/`: heading "Topic: <name>", post count, `PostList`, `Pager`),
`GotchasPage` (`/gotchas/`: intro "Each error is quoted verbatim, so pasting it into search finds the fix.", entries as code
with the excerpt, "None logged yet." when empty), `TopicLinks` on `PostPage`. `usePageTitle` ("Topic: <name>", "Gotchas");
trailing-slash rule from CMS-12. Nothing from `features/admin` or an editor package.

## 7. Result
