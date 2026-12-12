# CMS-05 — Topics and kinds

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Done |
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

- [x] Topics (slug from the name, the old blog's `topicSlug` rule); `/topics/<slug>/`; `/gotchas/` lists gotcha posts titled with their error text; `/posts/` paginated
- [x] The slug rule is one pure function `TopicSlug.of(name)` in the content domain: lower-case, every run of characters outside `[a-z0-9]` becomes `-`, leading and trailing `-` removed; unit-tested against the old blog's `topicSlug` on its real topics (for example "Risk Management" → `risk-management`) (derived)
- [x] A name whose slug is empty ("???") is refused with `400 VALIDATION_FAILED`; two names with one slug share one Topic, the first name is kept (derived; the find-or-create is CMS-01's, this feature tests it through the public page)
- [x] A Topic page lists only published posts; a Topic whose posts are all Drafts, Scheduled or Unpublished answers `404`, so a Draft's topic name never leaks (derived)
- [x] A gotcha entry shows `errorText` verbatim as its title (never the post title) and links to `/posts/<slug>/`; only `kind = 'gotcha'` posts appear; `errorText` is rendered as plain text in a code element (derived)
- [x] A post's `displayTitle` is the Error text for a gotcha and the title for other kinds, in every list (`/posts/`, Topic, series, search) (derived)
- [x] Every post page shows its Topics as links to `/topics/<slug>/`; the public post answer carries `topics: [{slug, name}]` (add the slugs if CMS-12 returned names only) (derived)
- [x] (hand-over from CMS-12) `/posts/`, Topic and Gotchas pages share one `PostList` and one `Pager`; the paging contract above (page from 0, size ≤ 100, `400` otherwise) is tested on all three endpoints
- [x] (hand-over from CMS-01) the `topics` and `post_topics` tables and the find-or-create exist; this feature adds no write path
- [x] Tests: unit `TopicSlugTest`; integration: Topic page with published, Draft and Unpublished posts, unknown Topic `404`, paging bounds, gotcha list with a gotcha and an article, no query runs per row (one fetch for the page's topics and one for authors)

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

Slices A (content) and C (frontend) done.

- A content: migration `V202612112100__content_posts_gotcha_index.sql` (partial index `posts_gotcha_idx`). Domain
  `topic.domain.TopicSlug.of(name)` (`Slugs.of` cut to 50 without a trailing `-`), now used by `TopicName.of`.
  `TopicStore.findBySlug`; `PostStore.publishedInTopic`, `countPublishedInTopic` (Topic filter as a semi-join on
  `post_topics`), `publishedGotchas`, `countPublishedGotchas`. Application `post.application.BrowsePublicPosts`
  (`listTopicPosts`, `listGotchas`, `@Transactional(readOnly = true)`, no permission) with records `TopicPostPage
  {topic, items, page, size, total}`, `GotchaEntry {slug, errorText, excerpt, publishedAt}`, `GotchaPage`; it reuses
  CMS-12's `PostSummary` mapping (`ReadPublicPosts.summary`, now package-private). Controller `PublicBrowseController`
  (`listTopicPosts`, `listGotchas`, `Cache-Control: public, max-age=60` like CMS-12). The Topic is looked up, then the
  count of its Published Posts: zero gives the same `404 NOT_FOUND` ("Topic not found.") as an unknown Topic. Tests:
  `TopicSlugTest` (15), `BrowsePublicPostsTest` (6: statuses and display title, a page of 25 reads posts + count once
  and Topics once, Draft-only and unknown Topic `404`, paging bounds on both, gotchas only and verbatim, empty list),
  `BrowsePublicPostsIT` (7: Topic page with Published, Draft, Unpublished and other-Topic posts; a page of 25 and the
  26th on page 2 with every Post's Topics; `404` for an all-unpublished and an unknown Topic with one identical body
  that never holds the name; `400` for `page=-1`, `size=0`, `size=101` on both endpoints; two spellings through `POST
  /api/v1/posts` share one Topic with the first name, and `"???"` is `400 VALIDATION_FAILED`; Gotchas with a Published
  gotcha, a Draft gotcha and an article; default size and a page past the end).
- C frontend: `features/blog` hooks `useTopicPosts`, `useGotchas` (keys `blogKeys.topicPosts`, `blogKeys.gotchas`),
  types `TopicView`, `TopicPostPage`, `GotchaEntry`, `GotchaPage`, `topicPath`; `TopicLinks` (Topics as links to
  `/topics/<slug>/`) on `PostPage` and in `PostList`; `usePageParam` (the `?page=` rule, also used by `PostListPage`
  now); pages `TopicPage` ("Topic: <name>", post count, `PostList`, `Pager`, not-found on `404`) and `GotchasPage`
  (intro, Error text in `<code>` as the link to the Post, date, Excerpt, `Pager`, "None logged yet."). Routes
  `topics/:slug` and `gotchas` behind `TrailingSlashRoute` in the public group (Caddy already answers `301` for both,
  CMS-12 D). Tests: `TopicPage` (4), `GotchasPage` (2), `PostPage` (+1 Topic links), `router.posts` (+2 addresses).
- Checks: `./mvnw clean verify -Dmodule=content` (150 unit, 93 integration tests), `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (519), `build` with the bundle check green.
- Deviations: (1) no second index on `post_topics`: CMS-01's `post_topics_topic_idx (topic_id)` already serves the
  Topic filter, so the migration holds only `posts_gotcha_idx` and is named for it. (2) `TopicSlugTest` checks the rule
  on typical topic names ("Risk Management", "Order Flow & Liquidity", "XAU/USD" …), not on the old blog's real list:
  `../edgefromzero.dev` is not on the build machine. (3) The lists show no Author (CMS-12's `PostSummary` has none), so
  a page reads Posts, count and Topics once each and the member directory never; the "one fetch for authors" of §3 is
  zero fetches. (4) The Gotchas page shares the `Pager` but not `PostList`: its entries are `GotchaEntry` titled with
  the Error text in a code element (§6), not `PostSummary`. (5) The Topic links in `PostList` (not only on the Post
  page) keep every Post's Topics linked in every list.
