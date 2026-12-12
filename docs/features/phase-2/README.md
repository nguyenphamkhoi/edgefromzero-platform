# Phase 2 — Community

| | |
|---|---|
| Status | Done |
| Mode | Lite ([features/README.md](../README.md) §7) |
| Modules | content, forum, notification, admin, identity (trust levels, facades), common (sanitizer, dead letters), app (search, sitemap, Open Graph); frontend; deploy (Caddy routes, status files) |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2 |
| Goal | Blog CMS, forum, notifications, the rest of admin: write, review, schedule and publish a post with a YouTube video and code; it appears in RSS, the sitemap and search, with a Discussion thread; members reply, quote, mention, react, accept answers, report; moderators work the queue; shared links show a preview card |

## 1. Scope

Delivers the whole content module (posts, workflow, revisions, series, topics, slugs and redirects, images, the public
blog pages, search, RSS, sitemap, views, reading progress, preview, site pages), the whole forum module, in-app
notifications, preferences, digests and the newsletter (subscription and issues), the template editor, trust levels, and
the admin dashboard, moderation workspace, site settings, email and event health and review queue; Open Graph injection.

Left to later phases: rule alerts and weekly-review reminders (Phase 3: their notification types are reserved here), the
"Trade reviews" category content (Phase 3, JRN-15), the post and subscriber import (Phase 4), every Later row (syntax
highlighting CMS-17, related posts CMS-16, composer drafts FRM-16, Turnstile OPS-15 …). Going live needs the owner's
items of Phase 1 (W4–W11); the phase is complete without them.

## 2. Order of work

Every feature runs on `feat/phase-2/build` (built in a worktree branch `feat/<ID>-<name>`, squash-merged, §10).

| # | Feature | Spec | Depends on | Branch | Status |
|---|---|---|---|---|---|
| 0 | P0 Platform groundwork (chore, no spec) | §2 Slices | — | `feat/phase-2/build` | Done |
| 1 | CMS-01 Posts | [CMS-01](CMS-01-posts.md) | P0 | `feat/phase-2/build` | Done |
| 2 | FRM-01 Categories | [FRM-01](FRM-01-categories.md) | P0 | `feat/phase-2/build` | Done |
| 3 | NTF-01 In-app notifications | [NTF-01](NTF-01-in-app-notifications.md) | P0 | `feat/phase-2/build` | Done |
| 4 | ADM-05 Site settings | [ADM-05](ADM-05-site-settings.md) | P0 | `feat/phase-2/build` | Done |
| 5 | ADM-06 Email and event health | [ADM-06](ADM-06-email-and-event-health.md) | P0 | `feat/phase-2/build` | Done |
| 6 | CMS-02 Publishing workflow | [CMS-02](CMS-02-publishing-workflow.md) | CMS-01 | `feat/phase-2/build` | Done |
| 7 | CMS-18 Site pages | [CMS-18](CMS-18-site-pages.md) | CMS-01 | `feat/phase-2/build` | Done |
| 8 | FRM-03 Threads | [FRM-03](FRM-03-threads.md) | FRM-01, CMS-01 | `feat/phase-2/build` | Done |
| 9 | NTF-04 Preferences | [NTF-04](NTF-04-preferences.md) | NTF-01 | `feat/phase-2/build` | Done |
| 10 | NTF-06 Newsletter subscription | [NTF-06](NTF-06-newsletter-subscription.md) | NTF-01 | `feat/phase-2/build` | Done |
| 11 | CMS-12 Public blog pages | [CMS-12](CMS-12-public-blog-pages.md) | CMS-02, NTF-06 | `feat/phase-2/build` | Done |
| 12 | CMS-03 Revisions | [CMS-03](CMS-03-revisions.md) | CMS-02 | `feat/phase-2/build` | Done |
| 13 | FRM-04 Replies and quotes | [FRM-04](FRM-04-replies-and-quotes.md) | FRM-03 | `feat/phase-2/build` | Done |
| 14 | NTF-07 Newsletter issues | [NTF-07](NTF-07-newsletter-issues.md) | NTF-06, NTF-04, CMS-02 | `feat/phase-2/build` | Done |
| 15 | CMS-07 Post images | [CMS-07](CMS-07-post-images.md) | CMS-01 | `feat/phase-2/build` | Done |
| 16 | CMS-04 Series and lessons | [CMS-04](CMS-04-series-and-lessons.md) | CMS-12 | `feat/phase-2/build` | Done |
| 17 | CMS-06 Slugs and redirects | [CMS-06](CMS-06-slugs-and-redirects.md) | CMS-02, CMS-12 | `feat/phase-2/build` | Done |
| 18 | FRM-07 Accepted answer | [FRM-07](FRM-07-accepted-answer.md) | FRM-04, NTF-01 | `feat/phase-2/build` | Done |
| 19 | FRM-08 Pin, lock, move, hide | [FRM-08](FRM-08-pin-lock-move-hide.md) | FRM-04 | `feat/phase-2/build` | Done |
| 20 | ADM-07 Review queue | [ADM-07](ADM-07-review-queue.md) | CMS-03 | `feat/phase-2/build` | Done |
| 21 | CMS-05 Topics and kinds | [CMS-05](CMS-05-topics-and-kinds.md) | CMS-12 | `feat/phase-2/build` | Done |
| 22 | CMS-10 RSS | [CMS-10](CMS-10-rss.md) | CMS-02 | `feat/phase-2/build` | Done |
| 23 | FRM-06 Reactions | [FRM-06](FRM-06-reactions.md) | FRM-04 | `feat/phase-2/build` | Done |
| 24 | FRM-10 Subscriptions | [FRM-10](FRM-10-subscriptions.md) | FRM-04, NTF-04 | `feat/phase-2/build` | Done |
| 25 | OPS-12 Open Graph injection | [OPS-12](OPS-12-open-graph-injection.md) | CMS-06, FRM-03 | `feat/phase-2/build` | Done |
| 26 | CMS-08 Discussion thread per post | [CMS-08](CMS-08-discussion-thread-per-post.md) | CMS-06, CMS-12, FRM-04, FRM-08, FRM-10 | `feat/phase-2/build` | Done |
| 27 | CMS-13 View counts | [CMS-13](CMS-13-view-counts.md) | CMS-12 | `feat/phase-2/build` | Done |
| 28 | FRM-02 Tags | [FRM-02](FRM-02-tags.md) | FRM-03 | `feat/phase-2/build` | Done |
| 29 | FRM-15 Read tracking | [FRM-15](FRM-15-read-tracking.md) | FRM-04 | `feat/phase-2/build` | Done |
| 30 | NTF-05 Digests | [NTF-05](NTF-05-digests.md) | NTF-04, FRM-10 | `feat/phase-2/build` | Done |
| 31 | CMS-09 Search | [CMS-09](CMS-09-search.md) | CMS-12, FRM-03 | `feat/phase-2/build` | Done |
| 32 | CMS-14 Reading progress | [CMS-14](CMS-14-reading-progress.md) | CMS-04 | `feat/phase-2/build` | Done |
| 33 | FRM-05 @mentions | [FRM-05](FRM-05-mentions.md) | FRM-04, NTF-04 | `feat/phase-2/build` | Done |
| 34 | FRM-12 Reports and moderation queue | [FRM-12](FRM-12-reports-and-moderation-queue.md) | FRM-08, NTF-01 | `feat/phase-2/build` | Done |
| 35 | NTF-08 Template editor | [NTF-08](NTF-08-template-editor.md) | NTF-04 | `feat/phase-2/build` | Done |
| 36 | CMS-11 Sitemap and robots | [CMS-11](CMS-11-sitemap-and-robots.md) | CMS-04, CMS-05, FRM-03 | `feat/phase-2/build` | Done |
| 37 | CMS-15 Draft preview | [CMS-15](CMS-15-draft-preview.md) | CMS-03, CMS-12 | `feat/phase-2/build` | Done |
| 38 | FRM-09 Edit history | [FRM-09](FRM-09-edit-history.md) | FRM-04 | `feat/phase-2/build` | Done |
| 39 | FRM-11 Forum search | [FRM-11](FRM-11-forum-search.md) | CMS-09, FRM-02, FRM-07 | `feat/phase-2/build` | Done |
| 40 | FRM-13 Member activity | [FRM-13](FRM-13-member-activity.md) | FRM-06, FRM-07, FRM-12, FRM-15 | `feat/phase-2/build` | Done |
| 41 | FRM-14 Anti-spam | [FRM-14](FRM-14-anti-spam.md) | FRM-12, ADM-05 | `feat/phase-2/build` | Done |
| 42 | IDN-15 Trust levels | [IDN-15](IDN-15-trust-levels.md) | FRM-13, ADM-05 | `feat/phase-2/build` | Done |
| 43 | ADM-03 Dashboard | [ADM-03](ADM-03-dashboard.md) | CMS-13, FRM-12, ADM-06 | `feat/phase-2/build` | Done |
| 44 | ADM-04 Moderation workspace | [ADM-04](ADM-04-moderation-workspace.md) | FRM-08, FRM-12 | `feat/phase-2/build` | Done |

Why this order:

- P0 first: every later `api.ts` and error message depends on the `required` lists and the typed error codes (§8).
- CMS-01 builds the shared rich-text pieces (sanitizer, editor, viewer) and `MemberDirectory`; FRM-03 needs all three.
- CMS-12 before CMS-04, CMS-05, CMS-06, CMS-13: they add their parts to the post page and the public API it creates.
- CMS-08 after CMS-06, FRM-08 and FRM-10: it handles `content.post.slug-changed`, locks the thread with FRM-08's lock
  and makes the post's author Watching through FRM-10's subscriptions (decision 39: CMS-08 moved to wave 6, CMS-10 to
  wave 5 in its place).
- `identity.facade.MemberContacts.emailsOf` comes with NTF-01 (wave 1), because NTF-04 and NTF-06 both need it in wave 2
  (decision 42).
- FRM-13 builds `forum.facade.ForumActivity` (counts by query plus FRM-15's visit data, FRM-12's upheld reports);
  IDN-15 only consumes it. ADM-04 builds on FRM-12's queue, into which FRM-14 (same wave) puts its pending posts.
- NTF-04 before every feature that emails a notification: it owns `MemberContacts`, unsubscribe tokens and channels.

### Waves

At most 5 features at once (owner's request), each in its own worktree (§10). Every dependency sits in an earlier wave;
within a wave the features are independent. Merge in the order listed.

| Wave | Features | Shared files the merges will meet |
|---|---|---|
| 0 | P0 (alone, main working tree) | — |
| 1 | CMS-01, FRM-01, NTF-01, ADM-05, ADM-06 | `AdminLayout` menu and `groups/admin.tsx` (all but NTF-01); `PublicLayout` header (NTF-01 bell, ADM-05 banner); `errorMessages.ts`; `application.yml` (`platform.content`, `platform.notification`, `platform.admin`, `platform.site.beta`); `pom.xml` and `package.json` (CMS-01 only); identity `facade/` (CMS-01 B, NTF-01 B, ADM-05 B) |
| 2 | CMS-02, CMS-18, FRM-03, NTF-04, NTF-06 | `groups/public.tsx` and `router.tsx` (CMS-18, FRM-03, NTF-06); new lazy group `forum-write` (FRM-03); `SeedTemplates.CODES` (NTF-04, NTF-06); `PublicLayout` footer (CMS-18); content `post` package (CMS-02, CMS-18 reuse of the editor only) |
| 3 | CMS-12, CMS-03, FRM-04, NTF-07, CMS-07 | content `post` package and post controllers (CMS-12, CMS-03, CMS-07); `groups/public.tsx`, `router.tsx`, `deploy/prod/Caddyfile` (CMS-12); `SeedTemplates.CODES` (NTF-07); admin editor page (CMS-03, CMS-07) |
| 4 | CMS-04, CMS-06, FRM-07, FRM-08, ADM-07 | post page components (CMS-04, CMS-06); content public API (CMS-04, CMS-06, ADM-07); forum thread page and thread aggregate (FRM-07, FRM-08); `AdminLayout` menu (CMS-06, ADM-07) |
| 5 | CMS-05, CMS-10, FRM-06, FRM-10, OPS-12 | forum thread/reply application services (FRM-06, FRM-10); post page (CMS-05); `vite.config.ts` (CMS-10); `Caddyfile` (OPS-12) |
| 6 | CMS-08, CMS-13, FRM-02, FRM-15, NTF-05 | forum thread/reply application services (CMS-08 B, FRM-02, FRM-15); post page slots (CMS-08, CMS-13); thread list queries (FRM-02, FRM-15); `SeedTemplates.CODES` (NTF-05); `application.yml` jobs (CMS-13, NTF-05) |
| 7 | CMS-09, CMS-14, FRM-05, FRM-12, NTF-08 | identity `MemberDirectory` (FRM-05, FRM-12); notification subscribers (FRM-05 B, FRM-12 B); `app` package (CMS-09); `AdminLayout` (FRM-12, NTF-08) |
| 8 | CMS-11, CMS-15, FRM-09, FRM-11, FRM-13 | `app` package (CMS-11 next to CMS-09's search); forum search facade (FRM-11, built on CMS-09); member page (FRM-13); `Caddyfile` (CMS-11) |
| 9 | FRM-14, IDN-15, ADM-03, ADM-04 | `admin.facade.SiteSettings` keys (FRM-14, IDN-15); moderation pages (FRM-14 queue items, ADM-04); `AdminLayout` (ADM-03, ADM-04) |

Two front-end seams inside a wave (decision 58): NTF-06 mounts its newsletter setting on NTF-04's `/account/preferences`
page, and ADM-04's `kind` filter lists FRM-14's pending items. NTF-04 and FRM-14 merge first; NTF-06 and ADM-04 merge the
phase branch into their worktree before their C slice, and their backend slices do not depend on the other feature.

`api.ts` is never merged by hand: regenerated after each merge (`sh scripts/gen-api.sh`). `errorMessages.ts` is typed by
P0 (`Record<ErrorCodeValue, string>`), so a lost or doubled line fails `typecheck`. `SecurityConfig` needs no change in
this phase (every non-`/api` path is already open); a feature that changes it runs `-Dmodule=app` too.

### Slices and hand-overs

Slices: A = backend of the feature's module, B = a second module, C = frontend, D = deploy files. Migration prefix: the
feature's files are `V<prefix>00__…`, `V<prefix>01__…` in each module folder it touches (unique per feature, increasing by
wave, so an `ALTER` always follows its `CREATE`). "dn" = decision n of §3. A `(hand-over from X)` line becomes an
acceptance criterion with a test in the receiving spec (retro R4).

- **P0** (chore, no migration) · A1 common/app: springdoc customiser marking non-null record components `required` (R7),
  `ErrorCodeValue` enum schema from every `ErrorCode` enum (R6), `OpenApiDocumentIT` fails on an `operationId` ending in
  `_<n>` (R10) · A2 identity: permissions `DASHBOARD_VIEW`, `CATEGORY_MANAGE` (d13) · C: regenerate `api.ts`, drop the hand
  narrowing in `types.ts`, `errorMessages.ts` as `Record<ErrorCodeValue, string>`, Vitest `testTimeout: 15000`,
  `ADMIN_ENTRY_PERMS` + `POST_WRITE`, `MODERATION_QUEUE`, `DASHBOARD_VIEW` · D: CI `docker compose … config -q` and
  `check-env-example.sh` (R9); `upload-test.sh` wait 30 s · Docs: CODING_RULES R8, R11, R3 rules; LOCAL_DEVELOPMENT
  "Machines" (R12); build-phase skill §2.4 CI read (R1), §2.6 wave workflow (R2), close in three sub-agents (R5); remove
  the Phase 1 worktrees and their 8 `feat/<ID>-*` branches.
- **CMS-01** `V2026121101` · A content: `posts` (all DATABASE columns), `topics`, `post_topics`; `/api/v1/posts` create,
  edit, list mine/all (`POST_WRITE`); topics find-or-create (d15) · A0 common: `common.html.HtmlSanitizer` with policies
  POST and FORUM, jsoup added (d4) · B identity: `MemberDirectory.find(Set<UUID>)` (d7) · C: TipTap, `RichTextEditor`
  (editor chunk), `RichTextView`, `YouTubeLite`, `CodeBlock` (public), admin post list and editor pages (d5).
  Gives: (hand-over to FRM-03) the FORUM policy and `RichTextEditor variant="forum"`; (to CMS-07) a cover key is accepted
  only under `public/content/`, the picker comes with CMS-07; `ContentDataExporter` data and the `content.account-deletion`
  subscriber (`author_id` → NULL, d33).
- **FRM-01** `V2026121102` · A forum: `categories`, seeded system category "Blog discussions" (`BLOG_DISCUSSIONS`, undeletable),
  admin CRUD `/api/v1/admin/forum/categories` (`CATEGORY_MANAGE`), public list · C: admin categories page, `/forum` list.
  Gives: (to FRM-03) category counts and latest activity, which need threads; (to CMS-08) `CategoryStore.systemCategory`.
- **NTF-01** `V2026121103` · A notification: `notifications` table, application API `Notifications.notify(recipients,
  type, title, link, sourceEventId)` (unique per source event, type and member), list, unread count, mark one/all read
  (`/api/v1/me/notifications`, another member's row → 404), clean-up job after 180 days; types of d10 · B identity:
  `identity.facade.MemberContacts.emailsOf` (ADR 0031, d42) · C: bell in the layouts (polled every 60 s), notifications
  page in the account group. Extends `notification.account-deletion` (d33). Gives: (to NTF-04) the channel decision
  point inside `notify`; (to NTF-04, NTF-06) `MemberContacts`; (to FRM-05, FRM-07, FRM-10, FRM-12) the `notify` API.
- **ADM-05** `V2026121104` · A admin: `site_settings`, keys and validation in code (name, tagline, description, social
  links, banner, registration open, beta flag display, trust thresholds, per-level forum limits, quotas), cached,
  audited (`setting.changed`), `/api/v1/admin/settings` (`SITE_SETTINGS`), `GET /api/v1/public/site`, the property
  `platform.site.beta` bound to `SITE_BETA` (default true, d43) · B identity: register refuses with
  `403 REGISTRATION_CLOSED` when closed · C: settings page, public banner (d23). Gives: (to FRM-14, IDN-15)
  `admin.facade.SiteSettings` with the trust-level keys and defaults of ADR 0012 and d44; (to CMS-07, FRM-14) the quota
  keys; (to CMS-10) the site name and description; (to CMS-11) `platform.site.beta`.
- **ADM-06** `V2026121105` (no migration expected) · A0 common: `common.event.DeadLetters` list/redrive/discard over the
  six schemas (d31), each re-drive or discard one transaction on the Dead letter's own schema with its audit entry
  through that schema's outbox (d49) · A admin: `/api/v1/admin/dead-letters` (`EMAIL_HEALTH`), audit
  `dead-letter.redriven`/`discarded` recorded in the Dead letter's module, admin writes nothing ·
  B notification: failed deliveries list, retry (→ `PENDING`), discard (→ `DISCARDED`), `/api/v1/admin/email-deliveries`
  · C: one "Email and events" page. Gives: (to ADM-03) counts per module from `DeadLetters`.
- **CMS-02** `V2026121106` · A content: states and transitions in the `Post` aggregate (`409 POST_TRANSITION_INVALID`),
  submit (`POST_SUBMIT`), approve now/at a time, send back with comment, unpublish (`POST_PUBLISH`), audit `post.*`, job
  `content.publish-scheduled`, events `content.post.published`/`unpublished` (d17); `content.facade.PostDirectory` (published
  posts by id and slug, the whole record of d40) · C: workflow buttons on the editor page. Gives: (to CMS-03)
  `PostRevisionHook` (`onSubmitted`, `onPublishedEdit`, `onSentBack(comment)`), a no-op until CMS-03, the send-back
  comment kept in the audit entry meanwhile (d45); (to CMS-06) the first publication freezes the slug; (to CMS-08) the
  events; (to NTF-05, NTF-07, OPS-12, CMS-08) `PostDirectory`.
- **CMS-18** `V2026121107` · A content: `site_pages` seeded `about`, `privacy`, `terms` with placeholder text (W15),
  `PUT /api/v1/admin/pages/{slug}` (`SITE_SETTINGS`), `GET /api/v1/public/pages/{slug}` · C: admin page editor, public
  `/about/`, `/privacy/`, `/terms/`, footer links in `PublicLayout`.
- **FRM-03** `V2026121108` · A forum: `threads` (all columns, `thread_number_seq`, `search_vector`), create/view/list
  (latest, unanswered; `sort=top` answers `400` until FRM-06, d46), edit (author 24 h, `FORUM_MODERATE` always, d36), view
  ping (d37), mute check (d11), `forum.facade.ThreadDirectory` (`byNumber`, `byId`), the aggregate method
  `Thread.clearAcceptedAnswer(replyId)` (d46), `ForumDataExporter` data and `forum.account-deletion` (d33) · C: new lazy
  group `forum-write` (composer, lazy-loaded from the public thread page), `/forum/c/<slug>`, `/forum/t/<n>/<slug>` (d16).
  (hand-over from FRM-01) category counts and latest activity. Gives: (to FRM-04) the thread page's reply list slot; (to
  FRM-06) the `sort` parameter; (to FRM-07, FRM-08) `clearAcceptedAnswer`.
- **NTF-04** `V2026121109` · A notification: `preferences`, `unsubscribe_tokens` (ADR 0030), channel decision in `notify`
  (d10), email notifications as `email_deliveries` with an unsubscribe scope (`unsubscribe_type`, `unsubscribe_subscriber_id`
  added to the table), the sender issuing a fresh token per email at send time and adding the `List-Unsubscribe`
  headers (d41), templates `NOTIFY_*` (d30), `POST /api/v1/public/unsubscribe/{token}` (type and digest scopes),
  subscriber on `identity.user.banned` (d34) · C: `/account/preferences`, `/unsubscribe` page. (hand-over from NTF-01)
  `notify` gains the channel decision without changing its signature; `MemberContacts.emailsOf`. Gives: (to NTF-05,
  NTF-07) the scope on a delivery; (to NTF-07) the subscriber scope's effect, since `newsletter_subscribers` comes with
  NTF-06 in the same wave.
- **NTF-06** `V2026121110` · A notification: `newsletter_subscribers` (with `confirm_token_hash`, `confirm_expires_at`),
  `POST /api/v1/public/newsletter/subscriptions` (always `202`, honeypot, 3/hour/IP), confirm by fragment token (7 days),
  sensitive event `notification.newsletter.confirmation-requested` + own `sendNow` subscriber (d29), member one-click
  subscribe/unsubscribe `/api/v1/me/newsletter` · C: `/subscribe/` page, reusable `SubscribeForm`, account setting on
  NTF-04's page (d58). (hand-over from NTF-01) `MemberContacts.emailsOf` for a Member's address. Gives: (to CMS-12) the
  `SubscribeForm` for the post page; (to NTF-07) `NewsletterSubscribers.confirmedAfter`.
- **CMS-12** `V2026121111` · A content: public API `/api/v1/public/posts` (paginated) and `/posts/{slug}`, published
  only, author through `MemberDirectory` · C: `/`, `/posts/`, `/posts/<slug>/` (reading time = words / 220 rounded, at
  least 1; table of contents from h2/h3; YouTube lite; copy button; callouts; `[t=m:ss]` links; repo tag link; dates),
  trailing-slash rule in the router; `repoUrl` from `platform.content.trading-repo-url` (`TRADING_REPO_URL`, default the
  old site's repository) · D: Caddy 301 to the trailing-slash form (d16), the variable in `.env.example`, compose and
  `check-env-example.sh`. (hand-over from NTF-06) `SubscribeForm`
  under every post. Gives: slots on the post page for series navigation (CMS-04), discussion (CMS-08), view ping (CMS-13).
- **CMS-03** `V2026121112` · A content: `post_revisions` (reason check with `SUBMIT`/`EDIT_PUBLISHED`/`RESTORE`/`PREVIEW`/
  `IMPORT`, d45), list, view, restore as a new draft change; review comment stored on the newest `SUBMIT` revision through
  `onSentBack` · C: revisions panel in the editor. (hand-over from CMS-02) the revision hook. Gives: (to ADM-07) "last
  published revision" query (never a `PREVIEW` revision); (to CMS-15) revision numbers and the `PREVIEW` reason.
- **FRM-04** `V2026121113` · A forum: `replies`, reply to the thread or a reply, quote block (`blockquote[data-quote]`
  with author and link, added to the FORUM policy), edit window 24 h, soft delete with placeholder, `reply_count`,
  `last_reply_at`, `forum.reply.created` (`recipientIds` empty until FRM-10) · C: reply list (20 per page), composer reply
  and quote-selection. (hand-over from FRM-03) the reply slot.
- **NTF-07** `V2026121114` · A notification: `newsletter_issues`, `newsletter_sends`, compose (editor, or "from post" via
  `PostDirectory`), preview, test to self (`MemberContacts`), send within the cap by job `notification.newsletter-sender`
  with progress, archive, audit `newsletter.sent` (`NEWSLETTER_SEND`); `TemplateCheck` allows `th:utext` for `bodyHtml`
  only (d52) · C: admin issues pages. (hand-over from NTF-06) `confirmedAfter`; (hand-over from NTF-04) each issue
  delivery carries the subscriber scope, so the sender adds a fresh token (ADR 0030, d41), and this feature adds the
  subscriber scope's effect to the unsubscribe endpoint (row → `UNSUBSCRIBED`).
- **CMS-07** `V2026121115` · A content: `post_images`, `POST /api/v1/posts/images` (`POST_IMAGE_UPLOAD`, OPS-06,
  prefix `public/content/`, quota `quota.contentImageMb`), alt text required before submit, weekly `content.image-sweep`
  of orphans older than 7 days (d47) · C: paste and
  upload in the editor, cover picker. (hand-over from CMS-01) cover picker and key check.
- **CMS-04** `V2026121116` · A content: `series`, `series_lessons` (move, reorder; a post in at most one series),
  `/api/v1/series` (`POST_WRITE`), public `/api/v1/public/series/{slug}` · C: admin series pages, `/series/<slug>/`,
  "lesson n of m" with previous/next on the post page. Gives: (to CMS-14) the series page's progress slot.
- **CMS-06** `V2026121117` · A content: `redirects`, slug change of a published post only with a redirect in the same
  action (`REDIRECT_MANAGE`), chain collapse and loop refusal (`409 REDIRECT_LOOP`), `/api/v1/admin/redirects`, the
  public API answers 301 for an old slug, `content.post.slug-changed`, audit `redirect.*` · C: `/admin/redirects`.
  Gives: (to OPS-12) `PostDirectory.resolveRedirect(path)`; (to CMS-08) the event.
- **FRM-07** `V2026121118` · A forum: accept/change accepted answer (Q&A categories; thread author or `FORUM_MODERATE`),
  "solved", `forum.answer.accepted` (with `replyNumber`) · B notification: subscriber → `ANSWER_ACCEPTED` to the reply's
  author · C: accept button, answer under the first post, solved badge. (hand-over from FRM-03) `clearAcceptedAnswer` when
  the accepted reply is deleted.
- **FRM-08** `V2026121119` · A forum: pin (category/global), lock, move, hide and restore thread or reply
  (`FORUM_MODERATE`), all audited (`thread.*`, `reply.*`), hidden content excluded from every public read · C: moderator
  menu on the thread page. (hand-over from FRM-03) hiding the accepted reply calls `clearAcceptedAnswer`. Gives: (to
  CMS-08) the lock operation; (to FRM-12) hide/restore.
- **ADM-07** `V2026121120` · A content: review queue list (`IN_REVIEW`, `POST_PUBLISH`) and the last published
  revision · C: `/admin/review` with the word diff (d28) and the CMS-02 actions. (hand-over from CMS-03) the revision query.
- **CMS-05** `V2026121121` · A content: public topics (`/api/v1/public/topics/{slug}/posts`), gotchas (title = error
  text) · C: `/topics/<slug>/`, `/gotchas/`, topic links on the post page.
- **CMS-10** `V2026121122` (no migration) · A content: `/rss.xml` (30 latest, RSS 2.0, cache 600 s; channel title and
  description from `SiteSettings`) · D: Vite proxy for `/rss.xml` (Caddy already proxies it, OPS-07).
- **FRM-06** `V2026121123` · A forum: `reactions` (five kinds, toggle, own post refused `409 OWN_POST_REACTION`), counts
  in thread and reply reads · C: reaction bar. (hand-over from FRM-03) the "top" sort by reactions in a period (d46).
- **FRM-10** `V2026121201` · A forum: `subscriptions` (thread/category, Watching/Normal/Muted), `member_settings`
  (auto-watch), `recipientIds` on `forum.reply.created` (d19) · B notification: subscriber → `REPLY_IN_WATCHED` · C: watch
  control on thread and category pages, auto-watch setting on `/account/preferences`. (hand-over from FRM-04) the event's
  recipients. Gives: (to CMS-08) `Subscriptions.watch(userId, threadId)`; (to FRM-05) `RecipientPicker` with a
  mentioned-ids parameter, empty until FRM-05 passes it (d53).
- **OPS-12** `V2026121202` (no migration) · A app: `app.seo.OpenGraphController` for `/posts/{slug}/` and
  `/forum/t/{n}/{slug}` (ADR 0013 as amended), escaped values, 404 shell, 301 from the redirect table and to the canonical
  thread slug · D: Caddy routes (no Vite proxy: the dev server needs no preview tags), `OG_INDEX_HTML_PATH`
  (`platform.seo.index-html-path`), `og-default.png` (d35). (hand-over from CMS-06) `resolveRedirect`.
- **CMS-08** `V2026121203` · B forum: subscriber `forum.post-discussion` on `content.post.published`/`unpublished`/
  `slug-changed` (create once per post, lock, unlock, relink; d18), post author Watching through FRM-10's
  `Subscriptions.watch` · A content: the post page's discussion endpoint through
  `forum.facade.ThreadDirectory.discussionOf(postId)` · C: latest replies and link on the post page. (hand-over from
  CMS-06, FRM-08, FRM-01, FRM-10, CMS-02) the slug event, the lock, the system category, the watch, `PostDirectory`'s
  `authorId`.
- **CMS-13** `V2026121204` · A content: `post_views_raw`, `post_views_daily`, `view_salts`, view ping and job
  `content.view-rollup` (d25), counts on the staff post list · C: ping from the post page, counts column. Gives: (to
  ADM-03) `PostStats` facade.
- **FRM-02** `V2026121205` · A forum: `tags`, `thread_tags` (≤ 3), tag CRUD (`FORUM_MODERATE`), filter by tag · C: tag
  picker in the composer, tag filter, admin tags page.
- **FRM-15** `V2026121206` · A forum: `read_states`, `member_activity` visit data and the seen ping (d21), unread counts on
  lists, "jump to first unread" · C: unread badges, jump link.
- **NTF-05** `V2026121207` · A notification: `digest_runs`, `digest_settings`, job `notification.digests` (daily 07:00
  UTC, weekly Monday), only when something is new, `DIGEST` priority within the cap, new posts through `PostDirectory`
  (d10, d17), `TemplateCheck` allows `th:each` over a declared list (d52) · B identity:
  `MemberContacts.verifiedMembers(afterId, limit)` for the weekly candidates · C: digest frequency setting. (hand-over
  from NTF-04, FRM-10) digest-channel rows; the `DIGEST` unsubscribe scope on the delivery.
- **CMS-09** `V2026121208` · A content: `content.facade.PostSearch` (ADR 0015, `error_text ILIKE`) · B forum:
  `forum.facade.ThreadSearch` (title and first post) · A app: `GET /api/v1/public/search` (d24) · C: `/search/` with
  tabs. Gives: (to FRM-11) `ThreadSearch` to extend.
- **CMS-14** `V2026121209` · A content: `reading_progress`, `PUT/DELETE /api/v1/me/reading-progress/{postId}`,
  `GET /api/v1/me/reading-progress` (d27), exporter and deletion data · C: end-of-post marker, series progress.
- **FRM-05** `V2026121210` · A forum: `mentions` (≤ 10 per post, existing members only, no self), profile links in the
  sanitized body, `forum.member.mentioned` (with `replyNumber`) · B identity: `MemberDirectory.findByHandles`,
  autocomplete `GET /api/v1/public/members?prefix=` · B2 notification: subscriber → `MENTION` · C: `@` autocomplete in
  the composer. (hand-over from FRM-10) passes the mentioned ids to `RecipientPicker`, so they leave `recipientIds`
  (d19). Gives: (to FRM-14) the mention step as one call FRM-14 can delay until approval (d53).
- **FRM-12** `V2026121211` · A forum: `reports` (one open per reporter and target), auto-hide at 3 from trust level ≥ 2,
  queue (dismiss, hide, delete, mute through the identity endpoint, ban request), `forum.report.created`,
  `forum.report.decided` (d20) · B identity: `MemberDirectory.staffWith(role)` · B2 notification: subscribers →
  `MODERATION_QUEUE`, `REPORT_OUTCOME` · C: report dialog, `/admin/moderation` queue. Gives: (to FRM-13) upheld counts.
- **NTF-08** `V2026121212` (no migration) · A notification: `/api/v1/admin/email-templates` list, edit, preview with
  sample values (`TEMPLATE_EDIT`, `400 TEMPLATE_INVALID`), audit · C: template editor page with the variable list.
- **CMS-11** `V2026121213` (no migration) · A app: `/sitemap.xml` from `content.facade.ContentSitemap` and
  `forum.facade.ForumSitemap` (B slices), `/sitemap-index.xml` 301, `/robots.txt` (beta disallow; `Disallow: /preview`
  too, d56) · D: Caddy route for `/sitemap-index.xml` (the other two exist, OPS-07), Vite proxy for the three paths.
  (hand-over from ADM-05) `platform.site.beta`.
- **CMS-15** `V2026121214` · A content: `preview_tokens`, issue (`POST_WRITE`), a `PREVIEW` revision pins an unsubmitted
  draft, `POST /api/v1/public/preview` (d26) · C: "Share preview" in the editor, `/preview` page with `noindex`.
  (hand-over from CMS-03) `latestNumber`, `find` and the `PREVIEW` reason.
- **FRM-09** `V2026121215` · A forum: `reply_revisions` for thread first posts and replies (edit > 5 minutes after
  creation), "edited" marker, history for the author and `FORUM_MODERATE` · C: history dialog.
- **FRM-11** `V2026121216` (no migration expected) · A forum: filters category, tag and `solved=only|first` on
  `ThreadSearch` (d50) · C: filters in the forum tab of `/search/`. (hand-over from CMS-09) `ThreadSearch`.
- **FRM-13** `V2026121217` · A forum: `forum.facade.ForumActivity` (d21), public activity lists by handle (threads,
  replies, reactions received, accepted answers, hidden excluded), the handle resolved with FRM-05's
  `MemberDirectory.findByHandles` (no identity slice, d54) · C: activity tabs on `/members/<handle>`. (hand-over from
  FRM-15, FRM-12) visit data, upheld reports. Gives: (to IDN-15) `ForumActivity.activityOf(Set<UUID>)`.
- **FRM-14** `V2026121218` · A forum: per-level limits from `SiteSettings` (d22), link/image limits, honeypot `website`,
  `CaptchaVerifier`, trust-level-0 post with a link → `PENDING_APPROVAL` in the queue, forum image upload (prefix
  `public/forum/`, trust level ≥ 1, 50 MB quota, table `forum.images`), subscriber on `identity.user.banned` (d34) · C:
  image button by level,
  pending notice. (hand-over from FRM-12) pending items in the queue; (hand-over from FRM-04, FRM-05, FRM-10) a pending
  post publishes `forum.reply.created` and `forum.member.mentioned` only on approval, recipients computed then (d53).
- **IDN-15** `V2026121219` · A identity: job `identity.trust-levels` (nightly 02:30 UTC) from `ForumActivity` and
  `SiteSettings` thresholds, level 3 and locks (`PUT /api/v1/admin/users/{id}/trust-level`, `USER_MANAGE`), audit
  `user.trust-level-changed`, `identity.user.changed ["trustLevel"]` · C: level control on the admin user page.
  (hand-over from FRM-13, ADM-05) the facade and the thresholds.
- **ADM-03** `V2026121220` (no migration) · A admin: `/api/v1/admin/dashboard` (`DASHBOARD_VIEW`) from facades and
  `DeadLetters`, backup and restore status files (d32) · B: one read-only facade per module (identity `MemberStats`,
  forum `ForumStats`, notification `EmailStats`; content `PostStats` from CMS-13) · D: `restore-test.sh` writes
  `restore-status`, both files mounted read-only into the app · C: dashboard page (the admin home for staff).
  (hand-over from ADM-06, CMS-13) `DeadLetters.countByModule`, `PostStats`.
- **ADM-04** `V2026121221` (no migration expected) · A forum: hidden content list, filters, bulk dismiss · B identity:
  active mutes list for staff (`SANCTION_VIEW`) · C: `/admin/moderation` tabs (queue, hidden, muted). (hand-over from
  FRM-08, FRM-12) restore, the queue; the `kind` filter shows FRM-14's pending items once FRM-14 is merged (d58).

## 3. Decisions

| # | Question | Options | Decision (taken) and reason | Recorded in |
|---|---|---|---|---|
| 1 | Where the retro's OpenAPI items go (R6, R7, R10) | Inside CMS-01; own step | **P0**, its own `chore(platform)` commit before wave 1: every wave-1 feature regenerates `api.ts`; doing it inside one feature would conflict with the other four | §2 |
| 2 | Parallel work and migration versions | Serial; waves | Waves of ≤ 5 in worktrees, squash-merged in listed order; one prefix per feature (`V20261211HH`, `V20261212HH`) increasing by wave: an `ALTER` always sorts after its `CREATE` | §2 Waves, §10 |
| 3 | Columns of a table built over several features | Each adds its columns; first creates all | The feature that creates a table creates every column DATABASE lists for it; later features fill them | Specs §4 |
| 4 | HTML sanitizer | Per module; one in `common` | `common.html.HtmlSanitizer` (ARCHITECTURE §3), built by CMS-01 with jsoup (in §2), policies POST and FORUM with ADR 0009's limits; `*_text` from jsoup's text | CMS-01 |
| 5 | TipTap packages | ADR 0009's list only; TipTap's own extensions | TipTap's official `@tiptap/*` packages count as TipTap (ARCHITECTURE §2 names TipTap), versions pinned, only in the `editor` chunk | CMS-01, FRM-05 |
| 6 | MapStruct (retro R8) | Add now; map by hand | By hand into response records: the records are small and a processor added in parallel worktrees conflicts in `pom.xml`; CODING_RULES says so | P0 |
| 7 | `MemberDirectory` | Built by FRM-03; by CMS-01 | CMS-01 slice B (first caller): `find(Set<UUID>)` → handle, display name, avatar URL, trust level, roles, active Mute; later methods added by their features | CMS-01 |
| 8 | Who names notification recipients; where addresses come from | Notification reads forum; addresses in events | The producer names recipient ids; notification reads addresses through `identity.facade.MemberContacts` when it queues an email | [ADR 0031](../../adr/0031-notifications-producers-name-recipients-addresses-through-identity.md) |
| 9 | One-click unsubscribe without login | Fragment token; signed token; stored token in the path | Stored random token per Member and type (or subscriber), in the `List-Unsubscribe` URL path, not consumed; the body link uses the fragment | [ADR 0030](../../adr/0030-one-click-unsubscribe-tokens-in-the-url-path.md) |
| 10 | Channels and defaults | — | In-app = row; Email = row + email; Digest = row + next digest; Off = nothing. Defaults: `REPLY_IN_WATCHED` digest, `MENTION` email, `ANSWER_ACCEPTED`, `REPORT_OUTCOME`, `MODERATION_QUEUE` in-app, `NEW_POST` digest (digest or off only, read from `PostDirectory`, no rows); `RULE_ALERT`, `WEEKLY_REVIEW_DUE` reserved for Phase 3. Digest frequency per Member, weekly by default. Under a 90-a-day cap email is the exception | NTF-01, NTF-04, NTF-05 |
| 11 | Mute enforcement in the forum | Local copy fed by `identity.user.changed`; facade read | Every forum write reads `MemberDirectory` (`403 MEMBER_MUTED`); no copy, no forum subscriber to `identity.user.changed` | FRM-03, ARCHITECTURE §6.4 |
| 12 | Who may write in the forum | — | `FORUM_PARTICIPATE` (verified email) + no active Mute + FRM-14's trust-level limits; guests read every visible thread | FRM-03 |
| 13 | Permissions Phase 2 needs | Reuse; new | New `DASHBOARD_VIEW` (Author, Moderator, Administrator) and `CATEGORY_MANAGE` (Administrator); site pages `SITE_SETTINGS`, tags `FORUM_MODERATE`, trust-level lock `USER_MANAGE`, series and topics `POST_WRITE`, review `POST_PUBLISH`; Authors enter the admin area with `POST_WRITE` | P0 |
| 14 | API paths | — | Public reads `/api/v1/public/**`; Member actions `/api/v1/forum/**`, `/api/v1/me/**`; Author editing `/api/v1/posts/**`, `/api/v1/series/**`; staff pages `/api/v1/admin/**` | Specs §2 |
| 15 | Topics and slugs | Topic CRUD first; inline | Topics found or created by name in CMS-01 (slug: lower-case, runs of characters outside `[a-z0-9]` → `-`, trimmed: the old `topicSlug`); a post slug follows the same rule from the title (≤ 80, `-2` on a clash), frozen at the first publication | CMS-01, CMS-05, CMS-06 |
| 16 | Trailing slash and forum URLs | — | Old blog paths keep the trailing slash as canonical; Caddy answers 301 from the other form, the SPA router replaces it client-side; forum URLs `/forum`, `/forum/c/<slug>`, `/forum/t/<n>/<slug>` without slash, the number is the key | CMS-12, FRM-03, OPS-12 |
| 17 | Subscribers of `content.post.published` | Catalog's three purposes; forum only | Forum only (CMS-08): "newsletter draft" and "series followers" have no feature; digests read new posts through `PostDirectory` | ARCHITECTURE §6.4 |
| 18 | Discussion thread author and life | Post's author; the site | A system thread (`author_id` NULL, shown as the site) in "Blog discussions", the post's author Watching (through FRM-10's subscriptions, d39); unpublish locks, a later publication unlocks; a slug change rewrites the first post's link | CMS-08 |
| 19 | Reply notifications | — | `forum.reply.created` carries `recipientIds`: watchers (Watching level, or category watchers) minus the author, minus Muted, minus members mentioned in that reply (FRM-10 builds the picker with a mentioned-ids parameter; FRM-05, built later, passes the ids) | FRM-10, FRM-05, ADR 0031 |
| 20 | Report decisions | Per report; per target | A decision closes every open report of the target; `forum.report.decided` (new) tells the reporters; a ban request is a decision flag notified to Administrators | FRM-12 |
| 21 | Forum activity for profiles and trust levels | Counter table; queries | Counts by query (author indexes); `forum.member_activity` keeps visit data only (days visited, read minutes, last seen), fed by one "seen" ping per thread page, counted at most once a minute (DATABASE open question 1) | FRM-13, FRM-15 |
| 22 | Anti-spam counting | Attempt counters; own rows | Forum counts the member's own threads and replies of the last 24 h; limits per level are site settings (ADR 0012 defaults) | FRM-14 |
| 23 | Site settings | Table read by every module; facade | `admin.site_settings` (key → JSON, validated per key in code) behind `admin.facade.SiteSettings`, cached in memory and evicted on change (one instance); "rate limits" = forum per-level limits, the request limiter stays an environment setting; closed registration `403 REGISTRATION_CLOSED` | ADM-05 |
| 24 | Where the combined search endpoint lives | content; `app` | `app.search`, composed from `content.facade.PostSearch` and `forum.facade.ThreadSearch`, like the sitemap; ADR 0015's path kept | CMS-09, ARCHITECTURE §3 |
| 25 | Counting a view | On the API read; a ping | A ping from the post page; visitor hash SHA-256 of a per-day random salt + IP + user agent (salt in `content.view_salts`, deleted after its day); bots by a user-agent list; earlier days rolled into daily totals hourly | CMS-13 |
| 26 | "Single-use-per-revision" preview token | Consumed at first view; per revision | One token per revision, 7 days, reusable, shows that revision only; a new token replaces the earlier ones of the post; fragment link (ADR 0026), `noindex` | CMS-15 |
| 27 | Reading progress scope | Lessons only; any post | Any post; marked when the end of the body enters the viewport, or by hand; idempotent | CMS-14 |
| 28 | Revision diff | A diff library; own code | A small word-level diff written in the project (no library), side by side above a size cap | ADM-07 |
| 29 | Newsletter confirmation email | Stored delivery; sensitive event | A sensitive event `notification.newsletter.confirmation-requested` handled by notification's own subscriber with `sendNow` (the link never stored); a confirmed address gets nothing; a Member subscribes with the verified address, confirmed at once | NTF-06 |
| 30 | New email templates | Edit the first seed; a seed per feature | Files under `email-templates/`, codes appended to `SeedTemplates.CODES`, and one Java seed migration per feature (`ON CONFLICT DO NOTHING`) | NTF-04, NTF-05, NTF-06, NTF-07 |
| 31 | Dead letters across schemas | Admin reads six schemas; `common` service | `common.event.DeadLetters` (infrastructure, no business logic) used by admin; discard deletes the row, audited; no migration | ADM-06 |
| 32 | Backup state on the dashboard | — | The app reads the status lines the backup job writes (`BACKUP_STATUS_FILE`, and ADM-03 adds `RESTORE_STATUS_FILE`), mounted read-only; "unknown" when absent | ADM-03 |
| 33 | Export and deletion of Phase 2 data | — | Each feature adds its personal data to its module's exporter and `identity.user.deleted` subscriber: posts of a deleted Author → `author_id` NULL (shown as the site); forum keeps threads, replies, reactions, deletes subscriptions, read states, visit data, open reports filed; notification deletes notifications, preferences, digest settings, unsubscribe tokens and the linked subscriber row | ADR 0027, 0029 |
| 34 | `identity.user.banned` in Phase 2 | — | Notification discards the member's pending non-account deliveries (NTF-04); forum hides their pending-approval posts (FRM-14) | ARCHITECTURE §6.4 |
| 35 | Default share image | Owner provides; old site's | The old site's `public/og-default.png` (the owner's own asset) copied into `frontend/public/` by OPS-12 | OPS-12 |
| 36 | Edit window and history | — | Authors edit within 24 h (`409 EDIT_WINDOW_CLOSED`), `FORUM_MODERATE` always; FRM-09 keeps a revision for an edit more than 5 minutes after creation | FRM-03, FRM-04, FRM-09 |
| 37 | Thread view count | De-duplicated; simple | One ping per page load, bots excluded, no de-duplication: it sorts lists, it is not a statistic | FRM-03 |
| 38 | Forum images | FRM-03; FRM-14 | FRM-14 (owns the level rules: images from trust level 1, prefix `public/forum/`, 50 MB per member, ADR 0010); before it the forum composer has no image button | FRM-14 |
| 39 | Post author Watching on the Discussion thread, while `forum.subscriptions` comes with FRM-10 | FRM-10 adds it to CMS-08's subscriber; CMS-08 after FRM-10 | **CMS-08 moves to wave 6, CMS-10 to wave 5 in its place** (prefixes swapped: CMS-08 `V2026121203`, CMS-10 `V2026121122`): CMS-08 writes the row through FRM-10's `Subscriptions.watch`, as d18 says; neither feature has a dependant that moves | §2, CMS-08, FRM-10 |
| 40 | `PostDirectory`'s record | Minimal, grown by OPS-12 and CMS-08; complete at once | Complete in CMS-02: id, slug, title, excerpt, kind, error text, cover key and alt, author id, `publishedAt`, `updatedContentAt`; later features add methods only (`resolveRedirect`, CMS-06), so no wave edits another's record | CMS-02, ARCHITECTURE §6.1 |
| 41 | A stored hash cannot rebuild an unsubscribe link (ADR 0030 point 1 said "reused") | Raw token in the delivery's variables; fresh token per email | The delivery stores only its scope (`unsubscribe_type`, `unsubscribe_subscriber_id`); the email sender issues a fresh token per email at send time, so no raw token is ever stored; ADR 0030 amended | NTF-04, NTF-05, NTF-07, ADR 0030 |
| 42 | `MemberContacts.emailsOf` is needed by NTF-04 and NTF-06, both in wave 2 | NTF-04 builds it (NTF-06 waits); earlier | NTF-01 slice B (wave 1) builds it; NTF-05 adds `verifiedMembers(afterId, limit)` for the weekly digest candidates | NTF-01, NTF-05, ARCHITECTURE §6.1 |
| 43 | Who defines the beta flag the app reads | CMS-11; ADM-05 | ADM-05 (wave 1, the first reader) binds `platform.site.beta` to the existing `SITE_BETA` (default true); CMS-11's robots reuse it | ADM-05, CMS-11 |
| 44 | Defaults the plan and ADR 0012 leave open | — | Forum limits per level (threads/replies a day, links): 0 → 3/20/2 (ADR 0012), 1 → 10/50/5, 2 → 20/100/no limit, 3 → no limit; images from level 1, video from level 2; image quotas per member: content 200 MB, forum 50 MB, journal 500 MB (ADR 0010); every key editable in site settings | ADM-05, FRM-14, CMS-07 |
| 45 | Revision reasons and the send-back comment before CMS-03 | Widen the check in CMS-15; full list in CMS-03 | CMS-03 creates the reason check with `PREVIEW` (CMS-15 writes it; "last published" skips it); CMS-02's `PostRevisionHook` has `onSubmitted`, `onPublishedEdit`, `onSentBack(comment)`, a no-op until CMS-03, with the comment also in the audit entry | CMS-02, CMS-03, CMS-15, DATABASE §5 |
| 46 | Forum pieces another wave needs first | — | FRM-03 answers `sort=top` with `400` until FRM-06 adds it; FRM-03's aggregate offers `clearAcceptedAnswer(replyId)` so FRM-07 (reply deletion) and FRM-08 (reply hide), both wave 4, need nothing from each other | FRM-03, FRM-06, FRM-07, FRM-08 |
| 47 | Age of an orphan post image before the sweep deletes it | A day; 7 days | 7 days: an image pasted into a draft that is saved days later must survive | CMS-07, ARCHITECTURE §11 |
| 48 | Redirect scope and hit counting | Any path; post paths | Post paths `/posts/<slug>/` only, the only route that consults the table (narrows FEATURES' "old → new", which is all the old site needs for posts); hits counted on the public API's `301`, the facade stays read-only | CMS-06, DATABASE §5 |
| 49 | Dead-letter re-drive wrote module X's row and an admin audit row in one transaction (breaks B3) | Admin facade per module; `DeadLetters` in X's schema | `DeadLetters` re-drives or discards and records the audit entry through X's own outbox (`AuditRecorder.record(X, …)`) in one transaction on schema X; admin writes nothing; the entry reaches the audit log as `<X>.audit.recorded` | ADM-06, ARCHITECTURE §6.1 |
| 50 | "Filter by solved" (FEATURES) and "solved first when asked" (ADR 0015) | One mode; two | `solved=only` filters, `solved=first` orders solved threads first | FRM-11 |
| 51 | `404` or `403` | — | Another Member's own row → `404`; a missing permission on a public target (staff action, accepting in someone else's thread, lock, moderation) → `403` | ARCHITECTURE §7.3 |
| 52 | Digests and newsletter bodies need constructs `TemplateCheck` refuses | Free Thymeleaf; narrow extensions | Two extensions only: `th:each` over a declared list with `item.title`/`item.link` (NTF-05) and `th:utext` for `bodyHtml` (NTF-07); NTF-08 runs the same check | ARCHITECTURE §7.3 |
| 53 | Events of a post that waits for approval; mentions in the recipients | — | A pending post publishes `forum.reply.created` and `forum.member.mentioned` only when approved, recipients computed then (FRM-14); FRM-05 passes the mentioned ids to FRM-10's `RecipientPicker` | FRM-05, FRM-10, FRM-14, ARCHITECTURE §6.4 |
| 54 | Handle lookup for forum profiles | New `findByHandle`; reuse | FRM-13 uses FRM-05's `findByHandles` (live accounts, banned and muted included); no identity slice | FRM-05, FRM-13 |
| 55 | A Q&A category for the end-to-end check | Seed one; create it | The Administrator creates it at `/admin/forum/categories` in §6 step 9; only "Blog discussions" is seeded | §6 |
| 56 | `/preview` and crawlers | `noindex` only; also robots | Also `Disallow: /preview` in `robots.txt` outside beta | CMS-11 |
| 57 | Shape of a paged answer | — | `{items, page, size, total}`, `page` from 0, `size` 1–100 (a smaller cap where a spec says so) | CODING_RULES → Backend |
| 58 | Front-end seams inside one wave | Move features; merge order | NTF-06's setting on NTF-04's page (wave 2) and ADM-04's `kind` filter over FRM-14's items (wave 9): the giver merges first, the receiver merges the phase branch before its C slice; backends stay independent | §2 Waves |

No `/prototype` is needed; the publishing state machine is fixed by CMS-02's criteria and is unit-tested in the aggregate.

## 4. Gaps and conflicts in the documents

1. **Feature count:** the overview says 40; the list holds 44 (16 CMS, 15 FRM, 6 NTF, IDN-15, 5 ADM, OPS-12). Fixed in
   FEATURES.md.
2. **ARCHITECTURE §6.4** promises purposes no feature builds (`content.post.published` → newsletter draft, series
   followers), a forum subscriber to `identity.user.changed`, and an audit-only `notification.newsletter.unsubscribed`
   event (audit entries already travel as `<module>.audit.recorded`); it lacks a report-outcome event and the newsletter
   confirmation. Fixed: the rows rewritten with payloads and builders (decisions 11, 17, 19, 20, 29); the unsubscribe
   event removed (a subscriber's own unsubscribe is not a staff action; issue sends are audited).
3. **DATABASE `forum.member_activity`** keeps counters that duplicate the forum's rows. Fixed: visit data only (decision 21).
4. **DATABASE `content.posts.author_id` and `forum.threads.author_id`** must allow NULL (a deleted Author, a system
   thread). Fixed in DATABASE §5 and §6.
5. **Missing tables:** `content.view_salts`, `notification.unsubscribe_tokens`, `notification.digest_settings`. Added to
   DATABASE as drafts.
6. **ARCHITECTURE §11** lacks the post-image orphan sweep (ADR 0010) and the notification clean-up (180 days, DATABASE
   §8). Added, with the builders and times of the Phase 2 jobs.
7. **Caddyfile** already proxies `/rss.xml`, `/sitemap.xml` and `/robots.txt` (OPS-07) but lacks `/sitemap-index.xml` and
   the Open Graph routes; Vite proxies none of the four XML and text paths. Fixed by CMS-10 (Vite `/rss.xml`), CMS-11
   (Caddy `/sitemap-index.xml`, Vite for its three paths) and OPS-12 (Caddy routes only: the dev server needs no preview
   tags).
8. **CMS-12 lists pages other features own** (`/series/`, `/topics/`, `/gotchas/`, `/search/`, `/subscribe/`, `/about/`).
   Fixed: each page is built by the feature that owns its data (§2 slices); CMS-12 builds `/`, `/posts/`, the post page
   and the URL rules.
9. **FRM-01's counts and latest activity** need threads. Fixed: hand-over to FRM-03.
10. **No feature uploads forum images** although ADR 0009, 0010 and 0012 describe them. Fixed: decision 38.
11. **Two meanings of "post" and "muted"** (a blog Post and a forum message; a Mute Sanction and a Muted watch level).
    Fixed in GLOSSARY (Forum post, Watch level).
12. **FRM-12's "3 reports from trust level ≥ 2"** cannot happen before IDN-15 computes levels (every member is 0). Tests
    set levels directly; the end-to-end check runs it after IDN-15.
13. **ARCHITECTURE §7.1** lists no preview or unsubscribe token. Added (decisions 9, 26).
14. **ARCHITECTURE §3** gives `app` only the sitemap, robots and Open Graph. Added: the combined search (decision 24).

Found by the spec writers and reconciled before the planning commit:

15. **CMS-08's Watching row** needed `forum.subscriptions`, which FRM-10 creates in the same wave with a later prefix.
    Fixed: CMS-08 and CMS-10 swap waves (decision 39); CMS-08 uses FRM-10's `Subscriptions.watch`.
16. **Post path without the trailing slash** in ADR 0013 and FEATURES OPS-12, against decision 16. Fixed: both write
    `/posts/<slug>/` (ADR 0013 amended).
17. **`SITE_BETA` reached the app but no property read it**, and CMS-11 and ADM-05 each meant to define it. Fixed:
    ADM-05 binds `platform.site.beta` (decision 43).
18. **Facade records and methods** missing or grown by several features (`PostDirectory` fields, `discussionOf`,
    `ContentSitemap`, `ForumSitemap`, `PostStats`, `verifiedMembers`). Fixed: decision 40 and the table in ARCHITECTURE
    §6.1, each method with its builder.
19. **Paged answer shape** not written down. Fixed: CODING_RULES → Backend (decision 57).
20. **ARCHITECTURE §6.4** `forum.member.mentioned` and `forum.answer.accepted` lacked the reply number their links need.
    Fixed: `replyNumber` added.
21. **DATABASE §5, §6, §8** lacked columns and tables the specs need (`threads.edited_at`, `member_activity.last_counted_at`,
    `mentions` by target, `reactions` targets and time index, `reply_revisions` keys, `reports.hid_target`,
    `member_settings`, `images`, the newsletter confirmation columns, the delivery's unsubscribe scope, the `PREVIEW`
    revision reason). Fixed in DATABASE now, so each creating feature starts from the full row (decision 3).
22. **Cross-wave hand-overs inside the forum** (`sort=top` before reactions; clearing an accepted answer between FRM-07
    and FRM-08 in one wave; mentions before FRM-05). Fixed: decisions 46 and 53.
23. **ADR 0030 point 1** ("reused" token) cannot work with a stored hash, and a raw token in a queued delivery would be a
    stored secret. Fixed: decision 41, ADR 0030 amended, `newsletter_subscribers.unsubscribe_token_hash` dropped.
24. **`TemplateCheck`** refuses the loop of a digest and the body of a newsletter issue. Fixed: decision 52, noted in
    ARCHITECTURE §7.3.
25. **`MemberContacts`** needed by two wave-2 features. Fixed: NTF-01 builds it (decision 42); NTF-04's subscriber-scope
    unsubscribe effect moves to NTF-07, because `newsletter_subscribers` comes with NTF-06 in NTF-04's wave.
26. **ADM-06's re-drive** wrote a module's Dead letter and an admin audit row in one transaction, against B3. Fixed:
    decision 49.
27. **Open defaults** (forum limits of levels 1–3, the content image quota), the orphan-image age, the redirect scope, the
    404/403 rule, robots for `/preview`, the Q&A category of the end-to-end check, FRM-11's `solved` values: decisions 44,
    47, 48, 51, 56, 55, 50.
28. **FRM-03's references to decisions 37 and 38** for the edit window and the view ping were off by one. Fixed: 36, 37.

## 5. Money, accounts, secrets and missing tools

| Need | Fake or local adapter used now | Row in WAITING_ON_USER |
|---|---|---|
| Real email for notifications, digests and the newsletter | Mailpit locally; the shared daily cap applies the same | W7 (existing), L1 (list size) |
| Captcha on the subscribe form and the composer | `CaptchaVerifier` no-op, honeypot, rate limits, trust levels | A4 (existing) |
| Backup and restore status on the dashboard | Status files absent locally → "unknown" | W4, W6 (existing) |
| Text of the About, Privacy policy and Terms pages | Seeded placeholders, editable in admin | W15 (new) |
| Docker (Testcontainers, compose) | Present on the work machine; image build needs Docker Hub | — |

## 6. End-to-end check

At the close, on the work machine, local stack (Phase 1 §6 step 1, plus `SITE_BETA=true` and short crons where noted).
Accounts: the Administrator (TOTP), an Author (role added, TOTP set), Members `amy` and `ben` (verified), `cat` (new).

1. Author: `/admin/posts/new`, kind gotcha without error text → `400`; with title, excerpt 60 characters, two topics, a
   code block, a pasted YouTube link (stored as `data-youtube-id`), a pasted image with alt text, a callout, `[t=1:05]`.
   Saved `DRAFT`; `GET /api/v1/public/posts/<slug>` → `404`; the slug is not in `/rss.xml`, `/sitemap.xml` or search.
2. "Share preview" → `/preview#token=…` in a private window shows the draft with `noindex`.
3. Submit → `IN_REVIEW`; Administrator `/admin/review` shows it, sends back with a comment → `DRAFT`, comment visible;
   resubmit, approve for now + 2 minutes → `SCHEDULED`, still `404`; within a minute of the time → `PUBLISHED`; audit log
   has `post.submitted`, `post.sent-back`, `post.scheduled`, `post.published`.
4. `/posts/<slug>` → `301` to `/posts/<slug>/` (Caddy; client redirect in Vite); the page shows reading time, a table of
   contents, the YouTube thumbnail (no `youtube-nocookie.com` request before the click), the copy button, the callout,
   the timestamp link, the repo tag, published and updated dates, the subscribe form.
5. `/rss.xml` holds the post and validates; `/sitemap.xml` lists it, `/sitemap-index.xml` → `301`; `/robots.txt`
   disallows everything with `SITE_BETA=true`; `/search/?q=<word of the body>` finds it with a highlighted snippet; a word
   only in another draft finds nothing.
6. Within seconds a thread exists in "Blog discussions" with the excerpt and the link; `amy` replies; the post page shows
   the reply and the link. Add the post to a series → "lesson 1 of 1", the series page shows `amy`'s progress after she
   scrolls to the end.
7. Administrator changes the slug with a redirect → the old path answers `301` (API and the Open Graph route); the
   thread's link follows; a redirect back to the old slug → `409 REDIRECT_LOOP`. Unpublish → the thread is locked.
8. `curl -A "facebookexternalhit/1.1" localhost:8180/posts/<slug>/` → `og:title`, `og:image`, `og:url`; a title with
   `<script>` comes out escaped; a draft slug → `404` with the plain shell; `/forum/t/<n>/<wrong-slug>` → `301`.
9. The Administrator creates a Q&A category at `/admin/forum/categories` and two tags at `/admin/forum/tags` (only "Blog
   discussions" is seeded, decision 55). `amy` starts a thread in it with the two tags; `ben` replies quoting her and mentions `@amy` → `amy` gets a
   mention (bell within 60 s; Mailpit email with `List-Unsubscribe`); `ben` reacts 👍 to the thread; `amy` reacting to
   her own post → `409`; `amy` accepts `ben`'s reply → `ben` notified, the list shows "solved"; unread counts and "jump to
   first unread" work for `ben`.
10. `curl -X POST -d List-Unsubscribe=One-Click <List-Unsubscribe URL>` → `200`; the mention channel is off.
11. Moderator mutes `ben` → his reply → `403 MEMBER_MUTED`; `cat` (trust level 0) posts a link → pending approval, visible
    after the Moderator approves it in `/admin/moderation`.
12. After IDN-15 with lowered thresholds (site settings), the job gives `amy` level 1 and `ben` level 2 (profiles show
    it). Three level-2 reports on a reply hide it; the Moderator dismisses → visible again, reporters notified.
13. Newsletter: a guest subscribes at `/subscribe/` → confirmation link (fragment) → confirmed; the Administrator writes
    an issue from the post, sends a test to self, sends → progress to 100 %; Mailpit has it with the unsubscribe headers.
14. Digest with a one-minute cron: `amy` (weekly → daily for the test) gets one digest of watched threads and new posts;
    the next run sends nothing.
15. Site settings: close registration → `POST /api/v1/auth/register` → `403 REGISTRATION_CLOSED`; the banner shows on
    every page. Email and events: a failed delivery (SMTP stopped) retried after Mailpit is back; a planted dead letter
    re-driven. Dashboard shows the numbers of steps 1–14.
16. `amy` exports her data → `content.json` (reading progress), `forum.json`, `notification.json` filled; `ben` deletes his
    account (grace `PT2M`) → his replies show "Deleted member", his subscriptions are gone.
17. `SELECT count(*) FROM <schema>.event_dead_letters` → 0 in every schema (after the planted one of step 15).

## 7. Risks

| Risk | Mitigation |
|---|---|
| Five worktrees merging into shared files (§2 Waves) | Merge in listed order, one integration sub-agent per merge; `api.ts` regenerated, never merged; typed error messages; §6.4 and §11 rows written by this plan |
| Five Testcontainers builds at once exhaust Docker Desktop's memory | Docker Desktop ≥ 8 GB; the orchestrator starts the C slices of a wave while at most three A/B slices run checks |
| Large features overflow a worker (CMS-01, FRM-03, CMS-12, NTF-04, FRM-12) | Slices pre-cut above; CMS-01's common sanitizer and identity facade are separate slices |
| Guest JavaScript over 250 kB once TipTap arrives | TipTap only in the `editor` chunk; the composer is lazy from the thread page; `check-bundles.mjs` already fails a static import |
| Event seams between modules (most Phase 1 review findings sat there) | `(hand-over from …)` criteria with tests; producer and subscriber of an event in the same feature where possible |
| Mail cap consumed by tests or a large newsletter | Account emails first (ADR 0011); notification defaults favour in-app and digest (decision 10) |

## 8. Carried over from earlier phases

| Item (Phase 1 §9) | Assigned to |
|---|---|
| OpenAPI `required` lists (open item; R7) | P0 |
| R6 `ErrorCode` as an OpenAPI enum, typed `errorMessages.ts` | P0 |
| R1 read CI after every push; R2 wave workflow; R5 close in three sub-agents | P0 (build-phase skill), §10 |
| R3 shared catalogs; R4 hand-overs as criteria | §10 Standing constraints; §2 slices |
| R8 map by hand; R11 tests assert only their own rows | P0 (CODING_RULES), decision 6 |
| R9 compose `config -q` and env check in CI; R10 operationId check, Vitest `testTimeout` | P0 |
| R12 "Machines" in LOCAL_DEVELOPMENT; one Log line per feature | P0; §10 |
| Docker image build and production compose not run at the close | P0 tries `compose --profile app up --build`; else the Phase 2 close |
| OPS-11 `upload-test.sh` times out starting `fake-s3.mjs` on Windows | P0 (wait 30 s) |
| Authors hold none of `ADMIN_ENTRY_PERMS` | P0 (decision 13) |
| `identity.trust-levels` job; mute enforcement; `MemberDirectory` | IDN-15; FRM-03 and every forum write (decision 11); CMS-01 |
| Content and forum exporters and deletion subscribers | CMS-01, FRM-03 and each later feature (decision 33) |
| Leftover worktrees and `feat/<ID>-*` branches of Phase 1 | P0 |
| `IN_PROGRESS` export status | Deferred: a duplicate build only wastes work; revisit if exports grow slow |
| Two parallel unlinks on an account without a password | Deferred: the member acts on their own account and recovers with "forgot password" |
| IDN-11 avatar orphaned when the commit fails | Deferred (accepted in Phase 1) |
| OPS-10 SSH path; W4–W11, W13; questions W12, W14, A-rows | The owner (WAITING_ON_USER) |

## 9. Closing report

Written by the close's checks-and-documents steps (2b, 2c) on the Linux cloud machine (Docker started by hand,
Java 21, Node 22), 2026-12-12. Step 3 (retrospective, phase status) and the merge are the orchestrator's.

### Features and review

- Every feature of §2 is `Done` (P0 and the 44 specs); none is `Blocked`, none `Done (unverified)`, so no feature is
  carried over. Every spec's criteria are ticked and its Result filled, except OPS-12's `og-default.png` criterion (the
  owner's asset, open item below). FRM-06's criteria were left unticked by its worker although its Result and tests
  (`ReactionsIT`, 14 tests) meet them; ticked at the close.
- The phase-wide code review (build-phase §3 step 1) was **not run**: the branch diff against `main` is 123k lines over
  1385 files, beyond one review run. Each feature shipped with its own tests and its module checks (§10 Log).

### Checks run

| Check | Result |
|---|---|
| `(cd backend && ./mvnw clean verify)` (step 2a, the orchestrator's run, `/tmp/p2-full.log`) | BUILD SUCCESS: 1847 unit tests + 991 integration tests, 0 failures, 0 errors, 0 skipped |
| frontend `format:check`, `lint`, `typecheck`, after the close fix below | green |
| frontend `test` | 141 files, 808 tests passed |
| frontend `build` (with the bundle check) | green: the entry and the public chunk import no admin, journal or editor code |
| `sh deploy/prod/test/check-env-example.sh` | 33 variables, all listed, none with a value |
| `docker compose -f deploy/compose.yml --profile app config -q`; `docker compose -f deploy/prod/compose.prod.yml --env-file deploy/prod/.env.example config -q` | both green |
| Docker image build, plain `backend/Dockerfile` | **fails on this machine only**: `mvnw dependency:go-offline` cannot download (outbound HTTPS here goes through an intercepting proxy that the build containers do not trust). The three pinned base images pulled from Docker Hub without the `429` of P0 |
| Docker image build, proxy-aware copy of the Dockerfile kept outside the repository (the proxy's CA and settings added to the `web` and `jar` stages only; the runtime stage unchanged) | green in 3 min 42 s: frontend build and bundle check inside the build, jar packaged, runtime user `app` (10001), health check on `/livez`, `tesseract` 5.3.4, no certificate or `.env` in the image (`deploy-files` listed), 661 MB. The unmodified Dockerfile still needs a run where the registries are reachable (`deploy.yml` builds it on the next push of `main`) |
| `docker compose -f deploy/compose.yml --profile app up -d --wait` with that image (no `--build`, which would rebuild with the plain Dockerfile), then `down -v` | keys-init, web-init exited 0; app, caddy, postgres, mailpit healthy in 19 s; memory app 445–497 MiB, postgres 80–103 MiB, caddy 15 MiB, mailpit 8–19 MiB |
| Production compose `deploy/prod/compose.prod.yml` with `DOMAIN=localhost` (copy of `deploy/prod` in a scratch folder, the status files created as `deploy.sh` does), then `down -v` | app healthy; `https://localhost/` `200` with HSTS and `X-Robots-Tag: noindex, nofollow`; `http` → `308`; `/posts/abc` → `301 /posts/abc/`; the Open Graph route of an unknown post `404`; `robots.txt` disallows all; `sitemap.xml`, `rss.xml` `200`, `sitemap-index.xml` `301`; `/actuator/*` and `/v3/api-docs` reach only the SPA fallback (the app answers `404` on 8080). `docker stats` after the first page loads: app 310 MiB of 1.5 GiB, postgres 55 MiB of 1 GiB, caddy 14 MiB of 256 MiB (about 380 MiB of the 4 GB budget) |
| Playwright (`test:e2e`) | **not run**: no browser on this machine (`/opt/pw-browsers` is empty and the browser download host is blocked here). CI runs the smoke test on every push |

### End-to-end check (§6)

Run against the compose `app` profile through Caddy (`https://localhost:8443`), with an override file outside the
repository: `BOOTSTRAP_ADMIN_EMAIL`, deletion grace `PT2M` and the deletion job every minute, the trust-level job and the
daily digest every minute, a raised rate-limit budget. A script called the API, read the emails from Mailpit's API and
the rows with `psql`. Accounts: the Administrator (TOTP, from the bootstrap invitation), the Author (role added, TOTP
set), `amy`, `ben`, `cat` (registered and verified by mail). The Moderator's actions were taken by the Administrator,
who holds every Moderator permission. 127 checks passed; the notes below are the rest.

- Steps 1–5: all green. Gotcha without error text `400`; the post with two topics, code block, `data-youtube-id`, the
  uploaded image with alt text, callout and `[t=1:05]` saved `DRAFT`, `404` publicly and absent from RSS, sitemap and
  search; the preview link carries the token in the fragment and reads without login; submit, send back with a comment
  (seen by the Author), resubmit, approve for now + 2 min → `SCHEDULED`, published 30 s after the time; audit log
  `post.submitted`, `post.sent-back`, `post.scheduled`, `post.published`; `/posts/<slug>` → `301` (Caddy); the RSS 2.0
  document parses with its required elements; `/sitemap-index.xml` → `301`; `robots.txt` disallows all; search finds
  the body word with a marked snippet segment and not a word of another draft.
- Steps 6–8: all green. The Discussion thread in "Blog discussions" with the excerpt and the link; `amy`'s reply shows
  on the post's discussion; the series lists lesson 1 of 1 and `amy`'s reading progress; the slug change answers `301`
  on the old path (API and Open Graph route), the thread's link follows; changing the slug back → `409 REDIRECT_LOOP`
  (a redirect created from the live path is `409 REDIRECT_FROM_IN_USE`, as the spec says); `og:title`, `og:image`,
  `og:url`; a `<script>` title escaped; a draft slug `404`; `/forum/t/<n>/<wrong-slug>` → `301`; unpublish (run last,
  after step 16) locks the thread.
- Steps 9–10: all green. Q&A category and two tags; quote and `@amy` mention; the bell within seconds; the mention email
  with `List-Unsubscribe` and `List-Unsubscribe-Post`; `ben`'s 👍; `amy`'s own reaction `409 OWN_POST_REACTION`; the
  accepted answer notifies `ben` and the list shows solved; `ben`'s unread count 1 and first unread at the new reply;
  the One-Click POST `200` turns the mention channel `OFF`.
- Step 11: green. A mute needs an end date (`400` without one, IDN-16); muted `ben` → `403 MEMBER_MUTED`; `cat`'s
  link post pending, absent publicly, in the moderation queue, visible after approval.
- Step 12: green with level 2 at 3 replies (`amy` had 2, `ben` 3); three level-2 reports hide `amy`'s reply, the
  dismissal shows it again and the three reporters get the outcome notification.
- Steps 13–14: all green. Subscribe, confirmation link in the fragment, confirmed; issue from the post, test to self,
  send to 100 % (1 of 1), the issue in Mailpit with the unsubscribe headers; one daily digest of the watched thread and
  the new post, the next run sends nothing.
- Step 15: registration closed → `403 REGISTRATION_CLOSED`, the banner in `/api/v1/public/site`; a stored notification
  email failed while Mailpit was stopped, was listed in email health with its error and was sent by the sender's own
  retry once Mailpit was back (the admin retry answers `409` for a `PENDING` delivery, only `FAILED` ones); a planted
  dead letter (`content.post.published` for `forum.post-discussion`) re-driven to `REDRIVEN` without a second thread;
  the dashboard shows members, posts, forum, email and dead-letter numbers. A first try with a password-reset email
  showed that account emails (sensitive, ADR 0025) dead-letter after three relay rounds in about 3 s of SMTP outage and
  cannot be re-driven (open item).
- Step 16: `amy`'s export mail (token in the fragment) and ZIP: `content.json` (`reading_progress`), `forum.json`,
  `notification.json` filled; `ben` deleted after the two-minute grace, his subscriptions gone, his replies answer
  `author: null`, but the forum page showed them as "EdgeFromZero" (fixed, below).
- Step 17: dead letters `0` in forum, journal, notification, admin; content holds only the planted one (`REDRIVEN`),
  identity the password-reset one of step 15's first try (`DEAD`, by design).
- Not clicked (no browser on this machine; component tests cover them): step 4's table of contents, copy button,
  YouTube thumbnail without a `youtube-nocookie.com` request before the click, the subscribe form under the post; the
  bell and the site banner in the layout. Pages through Caddy (`/`, `/forum`, a thread, `/subscribe/`, `/admin`,
  `/search/`, `/posts/`) answer `200` with the SPA; an uploaded image is served under `/media/`.
- Clicks left to the owner: the post editor (paste a YouTube link and an image), the review page, the post page (table
  of contents, copy button, YouTube on click), the thread page (quote, mention, reactions, accept, jump to unread), the
  moderation workspace, site settings with the banner, the newsletter issue page with its progress, the dashboard.

### Fixes made at the close

- The forum page rendered a reply whose author deleted their account as "EdgeFromZero", the label of a system thread
  (the API answers `author: null` for both). `AuthorName` takes a `fallback`; `ReplyList` and `AcceptedAnswer` pass
  "Deleted member" (a reply always has an author). Test: `ThreadReplies.test.tsx` "shows Deleted member as the author
  when the account of the reply was deleted". The image of the end-to-end run predates this fix.
- `LOCAL_DEVELOPMENT.md`, production stack locally: `docker compose run -v platform_keys:/keys app
  generate-signing-key` fails on Docker Compose 5 (the service's read-only `keys` mount wins over `-v`: "cannot be
  written"); the steps now use plain `docker run`, as `DEPLOYMENT.md` does, and say to create the two status files.

### Documents brought up to date (2c)

- `DATABASE.md`: content, forum, notification and admin marked built (forum's `shared_trade_threads` stays draft for
  Phase 3); the migrations of `threads`, `replies`, the FRM-08 indexes and `newsletter_issues` named.
- `ARCHITECTURE.md` §3.2: the Moderator row names threads, pending posts and tags; the Administrator row names tags,
  email templates and email and event health.
- `LOCAL_DEVELOPMENT.md`: a "Cloud machine" row in Machines (what runs there and what does not); the production-stack
  steps above.
- Checked against the code with no change needed: ARCHITECTURE §6.4 (the 20 event types the code publishes and the 11
  subscribers), §11 (27 scheduled jobs, the per-module relay and clean-up as `<module>.…` rows); the 41 environment
  variables of `application*.yml` all in LOCAL_DEVELOPMENT, the 33 of `.env.example` all in `compose.prod.yml` (the
  env check); every table of the migrations in DATABASE; every ADR (0001–0031) in `docs/README.md`; the 44 specs'
  statuses equal §2's.

### Retrospective

- Parallel groups (forum, notification, admin) on their own branches merged cleanly into the phase branch; the only
  conflicts were in shared catalogs (ARCHITECTURE §6.4, errorMessages.ts, the generated api.ts). Proposal: keep the
  catalog rules of CODING_RULES §Workflow 6 and regenerate api.ts after every merge, as done here.
- Integration tests that assert on a shared seed row broke once a later feature added rows to it (CategoriesIT and the
  "blog-discussions" category after CMS-08). Proposal: seeds used by several features are asserted only by their own
  ids or keys, never by counts (the testing rules already say so; add it to the feature brief).
- A worker left a spec's criteria unticked although its Result met them (FRM-06). Proposal: the feature brief's last
  step checks the ticks against the Result.
- The phase-wide review did not fit one run at this size. Proposal: review each group's branch before it merges into the
  phase branch, so the close needs no review of the whole phase.

### Open items

- OPS-12: `frontend/public/og-default.png` (the old site's asset, decision 35) is still missing; the default `og:image`
  points to a missing file. Copy it from `../edgefromzero.dev` on a machine that has it.
- A thread whose author deleted their account still shows "EdgeFromZero" in the list and on the thread page: thread
  views answer `author: null` for a system thread and for a deleted account alike. A marker on `ThreadView` and the list
  items (for example `systemThread`) would tell them apart.
- Account emails (verification, reset, invitation; sensitive, ADR 0025) are retried by the relay for three rounds with
  a 1 s and 2 s backoff, so an SMTP outage longer than about 3 s turns them into dead letters that cannot be re-driven;
  the member has to ask again. A longer backoff for sensitive events would ride out a short outage.
- The unmodified Dockerfile was not built on this machine (above); `deploy.yml` builds it on the merge into `main`, so
  read that run before relying on the image.
- Playwright was not run at the close (no browser here); CI's run on the push of the close covers the smoke test.
- The §10 Open follow-ups stay open as written there (W12, W14, the editor's time zone, the "Forum" header link,
  `TRADING_REPO_URL`, NTF-06 address changes, FRM-04 reply pages, CMS-05 topics, FRM-10 category subscriptions, CMS-15
  `X-Robots-Tag`, CMS-11 sitemap size, FRM-05 mentions export, CMS-08 thread titles).

## 10. Orchestrator notes

### Standing constraints

**Machine.** The work machine: Windows 11, Docker Desktop (WSL2), Java 21, Node 22, `gh`; Git Bash
(`MSYS_NO_PATHCONV=1` for container paths); in `frontend/` run `corepack pnpm <x>`. Every check runs here, so features are
`Done`, not `Done (unverified)`. The Docker VM clock runs 1–2 s ahead: integration tests take times from the application
`Clock`, never PostgreSQL's `now()`. Tests reading POSIX file modes skip on this file system. Start every session with
`git fetch origin` and `git pull --ff-only` on `feat/phase-2/build`; push after every merge, then read the CI run of the
push before the next merge (`gh run list --branch feat/phase-2/build --limit 1`, `gh run view <id> --log-failed`).

**Parallel waves (owner's request).** A wave's features start together, each in `.worktrees/<ID>` (excluded through
`.git/info/exclude`) on branch `feat/<ID>-<name>` created from the current `feat/phase-2/build`, never from `main`, and
never pushed. In a worktree, fresh sub-agents build the slices one after another (A, B, C as listed in §2); the worker
does not commit to the phase branch. The orchestrator merges finished features in the wave's listed order:
`git merge --squash feat/<ID>-<name>` into `feat/phase-2/build`, conflicts resolved by one integration sub-agent, then
`sh scripts/gen-api.sh`, the module checks of every module the feature touched (`-Dmodule=<m>`, `-Dmodule=app` when
`app` or `SecurityConfig` changed), `spotless:check`, the frontend checks; one commit per feature
(`feat(<scope>): <ID> <summary>`), push. A later worktree of the same wave merges the phase branch into itself before
its own merge when it touches the files listed for the wave. Remove the worktree and its branch after the merge.

**Cloud machine (from P0 on).** The run continues on a Linux cloud machine with Docker (started by hand with
`dockerd`), Java 21 and Node 22, so every check runs and features are `Done`. There the features are built one after
another directly on `feat/phase-2/build` (no worktrees, one commit per feature in the order table), because one Maven
build with Testcontainers at a time is what the machine carries; the order of the table and the waves' dependencies are
kept. The owner may push to the same branch: `git pull --ff-only` (or a merge, never a rebase of pushed commits) before
every push, never a force-push.

**Shared files (R3).** `api.ts` is never merged by hand. ARCHITECTURE §6.4 and §11 rows for the planned events and jobs
are written by this plan: a worker adjusts its own row only. DATABASE: a worker edits only the rows of its own tables.
`errorMessages.ts`: one line per new code (typed, so `typecheck` catches a lost line).

**Rules carried from Phase 1.** `@SpringBootTest` outside `app` names `PlatformApplication` and `@Import`s nested test
configurations; web-slice tests name their controllers and import `SecurityConfig` with `WebSliceSecurityTestConfig`;
`PostgresTestBase` with `max_connections=500`; never set a per-class rate-limit budget; controllers avoid generic method
names; single-use links in the fragment (ADR 0026); one lock order in identity (administrator rows, then the account row);
a production variable goes into `compose.prod.yml` and `.env.example` and `check-env-example.sh` runs.

**Close (R5).** Three resumable sub-agents: checks (full `clean verify` once), end-to-end and deploy, documents; each
appends a Log line here. The §9 report lists the retrospective's proposals.

### Open follow-ups

- Docker image build and production compose of Phase 1 not rerun: P0 slice A tried `--profile app build` again and
  Docker Hub answered `429 Too Many Requests` for the pinned `eclipse-temurin` images; the Phase 2 close (R5 b) runs it.
- W12 (CI as verification) and W14 (deleting a banned member) are still the owner's questions.
- Phase 1 worktrees and their 8 `feat/<ID>-*` branches (P0): they exist only on the work machine; remove them there
  (`git worktree list`, `git worktree remove`, `git branch -D`) before wave 1 starts its own worktrees.
- The post editor's "Approve at…" (CMS-02) still picks in the browser's time zone; the review page uses the profile's
  (ADM-07). `PostWorkflowActions` takes `timeZone`, so the editor can pass the profile's when its tests mock `/api/v1/me`.
- The public header has no "Forum" link yet (FRM-01 built `/forum`); add it with FRM-03's pages or CMS-12's header work.
- CMS-12's `TRADING_REPO_URL` default (`https://github.com/nguyenphamkhoi/edgefromzero-trading`) was not checked
  against the old site (`../edgefromzero.dev` missing on the build machine); confirm it there.
- NTF-06: a Member's newsletter row follows the verified address at the time they subscribe; a row of an earlier
  address stays linked to them. Decide with IDN email-change work whether a confirmed address change moves the row.
- FRM-04's "reply to #n" and `#reply-<n>` links open page ⌈n / 20⌉; once FRM-08 hides replies, a reply can sit on an
  earlier page. A position lookup (`replyPage(number)` on the server) would make it exact if that matters.
- CMS-05: `TopicSlugTest` uses typical names, not the old blog's real Topic list (`../edgefromzero.dev` missing on
  the build machine); check its topics against `TopicSlug.of` with the import. The public header has no "Gotchas"
  link yet (the spec asked for none).
- FRM-10: a category's subscription rows stay when the (empty) category is deleted; lookups and the export ignore
  them. `ManageCategories.delete` could delete them in the same transaction.
- OPS-12: `frontend/public/og-default.png` (decision 35) is missing: copy the old site's `public/og-default.png` from
  `../edgefromzero.dev` on a machine that has it (not on the cloud build machine). Until then the default `og:image`
  points to a missing file.
- CMS-15: the SPA's `/preview` page is `noindex` by its meta tag only; Caddy could add `X-Robots-Tag` for `/preview`
  (CMS-11 adds `Disallow: /preview`, d56). Caddy's global `Referrer-Policy` may sit beside the API's `no-referrer` on
  `/api/v1/public/preview` (`header ?Referrer-Policy …` would keep the upstream value); the token is in the fragment, so
  no `Referer` carries it either way.
- CMS-11: `/subscribe/`, and `/`, `/posts/`, `/gotchas/`, `/forum` while they have no content, take the instance's start
  time as `lastmod` (no data behind them). The sitemap is built in memory per request (about 7 MB at the 50 000 cap, with
  a 10-minute cache header); stream it or cache it in the app if the forum grows that large.
- FRM-05: the forum data export has no `mentions` section (a member's mentions of others are in their exported posts);
  add one if mentions of the member should be exported too.

- CMS-08: a Discussion thread keeps the title its post had at the first publication; a later title change of the post
  does not rename it (the spec names none). `PostDiscussions.postPublished` could take the current title on a
  republication, or CMS-02 could publish an event for a title change.

### Log

- Plan written (44 features in 9 waves after P0; ADRs 0030, 0031; W15).
- 44 specs written and reconciled: decisions 39–58, §4 items 15–28; CMS-08 and CMS-10 swapped between waves 5 and 6;
  ADR 0013 and 0030 amended; DATABASE, ARCHITECTURE §6.1, §6.4, §7.3, §11, CODING_RULES, GLOSSARY updated.
- P0 slice A (backend, deploy, docs): `common.openapi` (`RequiredRecordComponents` marks record components `required`
  unless `@Nullable` or `@JsonInclude(NON_NULL)`, R7; `ErrorCodeValue` enum from every public `ErrorCode` enum and a
  `ProblemDetail` schema, R6); `OpenApiDocumentIT` fails on `_<n>` operation ids (R10; `login_1`, `get_1` renamed to
  `loginWithTotp`, `getPublicProfile`, and `get` to `getMyProfile`); nullable identity/admin record components annotated;
  `DASHBOARD_VIEW`, `CATEGORY_MANAGE` (d13, no migration: the role map is code); CI job `deploy-files` (R9);
  `upload-test.sh` waits 30 s; CODING_RULES R3, R8, R11, LOCAL_DEVELOPMENT "Machines" (R12), build-phase §2.4 CI read,
  §2.6 waves, close in three sub-agents (R1, R2, R5). Checks: `-Dmodule=app|identity|common|admin` and `spotless:check`
  green. Phase 1 worktrees and branches: on the owner's machine, not removed here.
- P0 slice C (frontend): `api.ts` regenerated; the features' `types.ts` alias the generated types (hand narrowing
  dropped); `errorMessages.ts` typed `Record<ErrorCodeValue, string>` with `TEMPLATE_INVALID`, `OAUTH_FAILED` and
  `TOO_MANY_REQUESTS` in a separate map; Vitest `testTimeout: 15000` (CODING_RULES worded with 15 s);
  `ADMIN_ENTRY_PERMS` + `POST_WRITE`, `MODERATION_QUEUE`, `DASHBOARD_VIEW` (d13; the frontend keeps no permission list).
  Checks: `format:check`, `lint`, `typecheck`, `test` (221), `build` with the bundle check green.
- CMS-01 Posts: A0 `common.html.HtmlSanitizer` (jsoup 1.24.1, POST and FORUM), A content posts and topics with
  `/api/v1/posts`, B `MemberDirectory.find`, C TipTap 3.35.2 editor chunk, `RichTextView`, `YouTubeLite`, `CodeBlock`,
  admin post list and editor pages. Checks: `-Dmodule=content|identity|common`, `spotless:check`, `gen-api.sh`; frontend
  `format:check`, `lint`, `typecheck`, `test` (277), `build` with the bundle check green. Follow-up: the generated
  `AuthorView` is `type: null` (springdoc customiser on a nullable record), hand-typed in the frontend.
- FRM-01 Categories: A forum `categories` with the seeded system category "Blog discussions", admin CRUD
  `/api/v1/admin/forum/categories` (`CATEGORY_MANAGE`), audit `category.*`, public list, `CategoryStore.systemCategory`;
  C `/forum` (`ForumHomePage`) and `/admin/forum/categories` (`CategoriesAdminPage`). Checks: `-Dmodule=forum`,
  `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (297), `build` with the bundle
  check green. Hand-overs to FRM-03 (counts, latest, `CATEGORY_NOT_EMPTY`) and CMS-08 (`systemCategory`).
- Platform fix (OpenAPI): `RequiredRecordComponents` resolves a `@Nullable` record component without the annotation
  (swagger-core had set the shared model's type to `null`) and writes `oneOf: [{$ref}, {type: null}]` (OpenAPI 3.1), so
  `api.ts` types `AuthorView | null`; `OpenApiDocumentIT` imports `SpringDocSecurityConfiguration`, so no operation
  lists a `jwt` query parameter or a `Jwt` schema. FRM-01's `latest` is `@Nullable` again (`null` in the JSON);
  `PostAuthor` aliases the generated `AuthorView`. Checks: `-Dmodule=common|app|content|forum`, `spotless:check`,
  `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (297), `build` with the bundle check green.
- NTF-01 In-app notifications: A notification `notifications` table (`V202612110300`), `Notifications.notify`
  (`MANDATORY`, `ON CONFLICT DO NOTHING`), `MyNotifications` with the four `/api/v1/me/notifications` endpoints, job
  `notification.notification-cleanup` (180 days), account deletion and data export extended (d33); B identity
  `MemberContacts.emailsOf` (d42); C the header bell (entry chunk, 60 s poll, latest 10) and `/account/notifications`.
  Checks: `-Dmodule=notification|identity`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`,
  `typecheck`, `test` (321), `build` with the bundle check green. Hand-overs: `notify` to FRM-05, FRM-07, FRM-10, FRM-12
  and the channel decision to NTF-04; `MemberContacts` to NTF-04, NTF-06.
- ADM-05 Site settings: A admin `site_settings` (`V202612110400`), 30 keys with types, limits and defaults in
  `admin.facade.SiteSettingKeys`, cached `SiteSettings` facade, `/api/v1/admin/settings` read and save (`SITE_SETTINGS`,
  `SETTING_INVALID`, audit `setting.changed`), `/api/v1/public/site`, `platform.site.beta` bound to `SITE_BETA` (d43);
  B identity `403 REGISTRATION_CLOSED` on register and `?error=REGISTRATION_CLOSED` for an OAuth login that would create
  an account; C `/admin/settings` (five tabs, only changed keys sent, reset to default per field), the Announcement
  banner, site name and Beta badge in `PublicLayout`, the closed register page. Checks: `-Dmodule=admin|identity|app|common`,
  `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (350), `build` with the bundle
  check green. Hand-overs: the trust and limit keys to FRM-14, IDN-15; the quota keys to CMS-07, FRM-14; the site name
  and description to CMS-10, OPS-12; `platform.site.beta` to CMS-11.
- ADM-06 Email and event health: A0 `common.event.DeadLetters` (list over the six schemas, `countByModule`, find,
  conditional re-drive and discard with the audit entry through the Dead letter's own outbox, d31, d49), A admin
  `/api/v1/admin/dead-letters` (`EMAIL_HEALTH`, `DEAD_LETTER_STATE_INVALID`, `DEAD_LETTER_NOT_REDRIVABLE`), B notification
  `/api/v1/admin/email-deliveries` (retry → `PENDING`, discard → `DISCARDED`, `DELIVERY_STATE_INVALID`, masked
  addresses), C `/admin/email-health` (`EmailHealthPage`). No migration. Checks: `-Dmodule=common|admin|notification`,
  `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (328), `build` with the bundle
  check green. Hand-over to ADM-03: `DeadLetters.countByModule(status)`.
- CMS-02 Publishing workflow: A content transitions in the `Post` aggregate (`409 POST_TRANSITION_INVALID`,
  `409 POST_NOT_EDITABLE` on edits in review or scheduled), `PostWorkflow` with `submitPost`, `approvePost` (now or at a
  time), `sendBackPost`, `unpublishPost`, audit `post.*`, events `content.post.published`/`unpublished`, job
  `content.publish-scheduled` (`V202612110600`), `content.facade.PostDirectory`, `PostRevisionHook` (no-op until CMS-03,
  the comment in the audit entry); C `PostWorkflowActions` on the editor page (read-only in review and scheduled).
  Checks: `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`
  (330), `build` with the bundle check green. Hand-overs: the hook to CMS-03, the events to CMS-08, `PostDirectory` to
  CMS-08, NTF-05, NTF-07, OPS-12, the frozen slug to CMS-06.
- CMS-18 Site pages: A content `site_pages` (`V202612110700`) with the Java seed of About, Privacy policy and Terms
  (placeholder text, W15), `/api/v1/admin/pages` list, read and save (`SITE_SETTINGS`, `PAGE_VERSION_CONFLICT`, audit
  `page.updated`), `/api/v1/public/pages/{slug}`; C `/admin/pages` and its editor, public `/about/`, `/privacy/`,
  `/terms/` behind `TrailingSlashRoute`, footer links in `PublicLayout`. Checks: `-Dmodule=content`, `spotless:check`,
  `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (378), `build` with the bundle check green.
  Hand-over: `TrailingSlashRoute` to CMS-12.
- FRM-03 Threads: A forum `threads` (`V202612110800`, `thread_number_seq`, `search_vector`), `startThread`,
  `editThread` (24-hour window, `FORUM_MODERATE` always, audit `thread.edited`), `listThreads` (latest, unanswered;
  `top` → `400` until FRM-06), `getThread`, `pingThreadView` (bots excluded), the Mute read through `MemberDirectory`
  (`ForumWriters`), `ThreadDirectory`, `Thread.clearAcceptedAnswer`, the exporter and `forum.account-deletion`; FRM-01
  hand-over (counts, latest, `CATEGORY_NOT_EMPTY`); C `/forum/c/<slug>`, `/forum/t/<n>/<slug>`, lazy group `forum-write`
  (composer at `/forum/new`, edit dialog), "Forum" in the public header. Checks: `-Dmodule=forum`, `spotless:check`,
  `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (387), `build` with the bundle check green.
  Hand-overs: the reply slot and `ForumWriters` to FRM-04, `sort` to FRM-06, `clearAcceptedAnswer` to FRM-07, FRM-08,
  pinned ordering to FRM-08, `ForumMemberErasure` to FRM-10–13, the `301` to OPS-12.
- NTF-04 Preferences: A notification `preferences`, `unsubscribe_tokens` and the delivery's unsubscribe scope
  (`V202612110900`), five `NOTIFY_*` templates (`V202612110901`), the channel decision inside the unchanged `notify`
  (one batched preference read, `MemberContacts` only for `EMAIL`), `DeliveryScope` + `EmailDeliveryService.enqueue(…,
  scope)`, a fresh token per send with `List-Unsubscribe`/`-Post` and `unsubscribeUrl`, `/api/v1/me/notification-preferences`
  (`CHANNEL_NOT_ALLOWED`), `POST /api/v1/public/unsubscribe/{token}` (type and digest scopes, `200 {}` always),
  `notification.ban-mail-stop`, erasure and export extended; C `/account/preferences` and `/unsubscribe`. Checks:
  `-Dmodule=notification`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (375),
  `build` with the bundle check green. Hand-overs: `DeliveryScope.digest()` to NTF-05, `DeliveryScope.newsletter` and the
  subscriber scope's effect to NTF-07, the page's settings place to NTF-05 and NTF-06 (d58).
- NTF-06 Newsletter subscription: A notification `newsletter_subscribers` (`V202612111000`) and the `NEWSLETTER_CONFIRM`
  seed (`V202612111001`), `POST /api/v1/public/newsletter/subscriptions` (`202 {}` always, in-memory 3/hour/IP limit,
  honeypot, `CaptchaVerifier`, `CAPTCHA_FAILED` added to common), the sensitive event
  `notification.newsletter.confirmation-requested` with its own `sendNow` subscriber (d29), the conditional confirm
  (`NEWSLETTER_TOKEN_INVALID`), `/api/v1/me/newsletter` through `MemberContacts` (`NEWSLETTER_EMAIL_UNVERIFIED`),
  `NewsletterSubscribers.confirmedAfter`, account deletion and export extended; C `/subscribe/`, `/subscribe/confirm`,
  `SubscribeForm`, the newsletter checkbox on `/account/preferences` (d58). Checks: `-Dmodule=notification|common`,
  `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (420), `build` with the bundle
  check green. Hand-overs: `SubscribeForm` to CMS-12, `confirmedAfter` to NTF-07.
- CMS-03 Revisions: A content `post_revisions` (`V202612111200`, the five reasons of d45), `StoredPostRevisionHook`
  replacing the no-op (`SUBMIT` on submit, `EDIT_PUBLISHED` on a live edit, the Review comment on the newest `SUBMIT`
  Revision on send back, `RESTORE` on a restore; the hook now takes the acting account), `listPostRevisions`,
  `viewPostRevision`, `restorePostRevision` (the shared edit of `ManagePosts`), `PostView.reviewComment`, Revisions in the
  data export; C the "Revisions" panel with viewer and restore on `PostEditorPage`, the "Sent back" banner. Checks:
  `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (413),
  `build` with the bundle check green. Hand-overs: `PostRevisions.lastPublished` to ADM-07; `PostRevisions.latestNumber`,
  `find` and `PostRevisionStore.append(…, PREVIEW, …)` to CMS-15.
- FRM-04 Replies and quotes: A forum `replies` (`V202612111300`), `postReply` (number and count under the thread's row
  lock, `409 THREAD_LOCKED`, `404 REPLY_NOT_FOUND`), `listReplies` (20 a page, hidden left out, deleted as placeholders),
  `editReply` (24-hour window, `FORUM_MODERATE` always, audit `reply.edited`), `deleteOwnReply` (soft, recount,
  `clearAcceptedAnswer`), `forum.reply.created` with `recipientIds: []`, replies in the exporter (d33); `common.html` Quote
  block in the FORUM policy (ADR 0009 amended); C `ReplyList` in the thread page's slot, Reply, Quote on a selection,
  composer and edit dialog in `forum-write`. Checks: `-Dmodule=forum|common`, `spotless:check`, `gen-api.sh`; frontend
  `format:check`, `lint`, `typecheck`, `test` (427), `build` with the bundle check green. Hand-overs: the event to FRM-10
  (`recipientIds`) and FRM-05; `threads_accepted_reply_fk` to FRM-07 (the table exists now); reply hide/restore to FRM-08
  (`replies.status`, recount through `ThreadStore.updateReplies`); `reply_revisions` to FRM-09 (the edit sets
  `edited_at` only).
- CMS-12 Public blog pages: A content `ReadPublicPosts` with `GET /api/v1/public/posts` (`listPublicPosts`, paged,
  newest first) and `/{slug}` (`viewPublicPost`), Published only (one lookup, the same `404` for every other status),
  `ReadingTime`, display title, `coverUrl`, `repoUrl` from `platform.content.trading-repo-url` (`TRADING_REPO_URL`), the
  Author through one `MemberDirectory.find`; no migration (CMS-01's index); C `/`, `/posts/`, `/posts/<slug>/` behind
  `TrailingSlashRoute`, `PostBody` (`RichTextView` gained a `renderHeading` hook), table of contents, `[t=m:ss]` links,
  repo tag link, dates, `SubscribeForm` under every post, empty slots `SeriesNav`, `DiscussionPanel`, `useViewPing`;
  D Caddy `301` to the slash form with the query kept, the variable in `compose.prod.yml` and `.env.example`. Checks:
  `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (471),
  `build` with the bundle check green; deploy-files checks and `caddy validate` plus a live redirect check in
  `caddy:2.8.4-alpine`. Hand-overs: `SeriesNav` and `PostSummary` to CMS-04, CMS-05; `DiscussionPanel` to CMS-08;
  `useViewPing` to CMS-13.
- CMS-07 Post images: A content `post_images` (`V202612111500`), `uploadPostImage` (`POST_IMAGE_UPLOAD`, OPS-06
  processing, key `public/content/<yyyy>/<uuid>.<ext>`, quota `quota.contentImageMb` through `PostImageStore` as the
  content `StorageQuota`, the file removed on rollback), `listRecentPostImages` for the cover picker, body images only
  under `/media/content/` (`400`), the cover key must be an uploaded image (CMS-01 hand-over), `409
  POST_IMAGE_ALT_MISSING` at submit, approve and a Published edit, `post_id` set on save, job `content.image-sweep`
  (weekly, 7 days, d47, 200 a batch, `SKIP LOCKED`, also keeps Site page images), images in the data export; C the
  editor's Image tool, paste and drop with progress and the alt dialog, the red outline, `CoverPicker` on
  `PostEditorPage`, Submit blocked while an image lacks alt. Checks: `-Dmodule=content`, `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (460), `build` with the bundle check green.
- ADM-07 Review queue: A content `content.review` (no migration): `listReviewQueue` (`IN_REVIEW`, oldest submission
  first, the newest `SUBMIT` Revision joined laterally in the page query, Authors in one `MemberDirectory.find`) and
  `viewReviewItem` (`404` unless in review, `base` = `PostRevisions.lastPublished`), both `POST_PUBLISH`; C
  `/admin/review` and `/admin/review/:postId` with `shared/diff/wordDiff` (own Myers word diff, side by side above 20
  000 words, d28) and `WordDiffView`, the CMS-02 actions with `onDone`/`onError`, "Approve at…" in the profile's time
  zone (`shared/time/zonedTime`, CMS-02 follow-up decided), menu "Review". Checks: `-Dmodule=content`, `spotless:check`,
  `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (467), `build` with the bundle check green.
- CMS-10 RSS: A content `GET /rss.xml` (`viewRssFeed`, `@Hidden`, outside the OpenAPI document): `ReadRssFeed` reads the
  30 newest Published Posts and their Topics in one query each, the channel title and description from `SiteSettings`
  (a blank description falls back to the site name), `feed.domain.RssDocument` writes RSS 2.0 with the JDK
  `XMLStreamWriter` (XML 1.0 illegal characters removed, RFC 822 dates in GMT, `atom:link rel="self"`,
  `lastBuildDate` = newest item, left out for an empty blog), `application/rss+xml; charset=UTF-8`,
  `Cache-Control: public, max-age=600`; D Vite proxies `/rss.xml`. No migration. Checks: `-Dmodule=content`,
  `spotless:check`, `gen-api.sh` (no change); frontend `format:check`, `lint`, `typecheck`, `test` (510), `build` with
  the bundle check green.
- CMS-05 Topics and kinds: A content `TopicSlug.of` (used by `TopicName`), `posts_gotcha_idx` (`V202612112100`, no
  second `post_topics` index: CMS-01's serves), `BrowsePublicPosts` with `GET /api/v1/public/topics/{slug}/posts`
  (`listTopicPosts`, `404` for an unknown Topic or one with no Published Post) and `GET /api/v1/public/gotchas`
  (`listGotchas`, Error text verbatim), CMS-12's paging and `PostSummary`; C `TopicPage`, `GotchasPage`, `TopicLinks`
  on the Post page and in `PostList`, `usePageParam`, routes behind `TrailingSlashRoute`. Checks: `-Dmodule=content`,
  `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (519), `build` with the bundle
  check green.
- CMS-04 Series and lessons: A content `series`, `series_lessons` (`V202612111600`; deferrable position unique,
  `series_lessons_post_uq`), `/api/v1/series` (`POST_WRITE`, `SERIES_SLUG_TAKEN`, `SERIES_NOT_EMPTY`,
  `POST_IN_OTHER_SERIES`), public `/api/v1/public/series/{slug}`, the post's optional `series` through the port
  `SeriesNavigation` (Published Lessons only); C `/admin/series`, `/admin/series/:id`, `/series/<slug>/`, `SeriesNav`.
  Checks: `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`
  (533), `build` with the bundle check green. Hand-overs: `LessonProgressSlot` and `SeriesProgressSummarySlot` to
  CMS-14; Series pages to CMS-11's sitemap.
- CMS-06 Slugs and redirects: A content `redirects` (`V202612111700`), `PUT /api/v1/admin/posts/{id}/slug`
  (`changePostSlug`, frozen slugs only: post update, collapse to one hop, new Redirect, `content.post.slug-changed` and
  audit `post.slug-changed`/`redirect.created` in one transaction), `/api/v1/admin/redirects` search, create, retarget,
  delete (`REDIRECT_MANAGE`, `SLUG_NOT_FROZEN`, `REDIRECT_LOOP`, `REDIRECT_EXISTS`, `REDIRECT_FROM_IN_USE`, audit
  `redirect.*`), the public API's `301` for an old slug to a Published post with `hits`, a Redirect source taken for a
  new slug (`-2`), `PostDirectory.resolveRedirect`; C `/admin/redirects` (`RedirectsPage`), "Change address" on the
  editor, `useCanonicalSlug` on the post page. Checks: `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend
  `format:check`, `lint`, `typecheck`, `test` (530), `build` with the bundle check green. Hand-overs:
  `resolveRedirect` to OPS-12, the event to CMS-08; the §6.4 audit row text is in the spec's "Docs to apply".
- CMS-13 View counts: A content `V202612120400` (`post_views_raw`, `post_views_daily`, `view_salts`), package
  `content.view`: `VisitorHash`, `KnownBots`, `RecordPostView` with `POST /api/v1/public/posts/{slug}/views`
  (`recordPostView`, `204` for every Published Post, `404` otherwise), job `content.view-rollup` (hourly at :05,
  `platform.content.view-rollup-cron`, 10 000 a batch in one statement, then past salts deleted), `views` on the staff
  list (one grouped query, daily + raw rows of every day), `content.facade.PostStats` (`counts()` → `PostCounts`,
  `views(from, to)`, `DASHBOARD_VIEW`); C `useViewPing` (once per page load and Slug, errors ignored, no retry), Views
  column on `/admin/posts`. Checks: `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`,
  `typecheck`, `test` (523), `build` with the bundle check green. Hand-over: `PostStats` to ADM-03.
- FRM-10 Subscriptions: A forum `subscriptions`, `member_settings` (`V202612120100`), the thread and category
  subscription endpoints (get, set with `FORUM_PARTICIPATE`, clear back to inheriting) and `/api/v1/me/forum-settings`,
  Auto-watch on a new thread and reply, `RecipientPicker` filling `recipientIds` of `forum.reply.created`,
  `Subscriptions.watch`, erasure and export extended; B notification `notification.watched-reply` → `REPLY_IN_WATCHED`;
  C `WatchControl` on the thread and category pages, `AutoWatchSetting` on `/account/preferences`. Checks:
  `-Dmodule=forum|notification`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`
  (528), `build` with the bundle check green. Hand-overs: `Subscriptions.watch` to CMS-08, the mentioned-ids parameter
  of `RecipientPicker` to FRM-05, the recipients on approval to FRM-14, `REPLY_IN_WATCHED` rows to NTF-05.
- OPS-12 Open Graph injection: A app `app.seo` (`IndexHtmlTemplate` read once from `platform.seo.index-html-path`,
  `OpenGraphTags` writer with every value escaped, `PreviewPages`, `@Hidden` `OpenGraphController` on `/posts/{slug}/`,
  `/posts/{slug}` and `/forum/t/{number}/{slug}`: `200` with the tags, `404` plain shell for drafts and unknown or
  hidden pages, `301` from the Redirect table and to the canonical Thread slug, `503` without a template); D Caddy
  `@preview` matcher (GET/HEAD, `Accept *text/html*`), `OG_INDEX_HTML_PATH` in both compose files and `.env.example`.
  No migration. Checks: `-Dmodule=app`, `spotless:check`, `check-env-example.sh`, `caddy validate` and a live routing
  check in `caddy:2.8.4-alpine`; no frontend change. Open: `og-default.png` (old site missing on the build machine).
- CMS-09 Search: `common.search` (`SnippetSegment`, `Snippets`: `ts_headline` with two marker characters split into
  plain-text segments); A content `content.facade.PostSearch` (`JdbcPostSearch`: Published only, Gotcha Error text
  `ILIKE` first, then `ts_rank_cd`, `published_at`); B forum `forum.facade.ThreadSearch` + `ThreadSearchRequest(q)`
  (`JdbcThreadSearch`: visible, not deleted, title and first post); A app `GET /api/v1/public/search` (`searchSite`,
  `app.search.SiteSearch`, scopes `posts|forum|all`); no migration (CMS-01 and FRM-03 built the vectors); C
  `/search/` (`SearchPage`, tabs with counts, `<mark>` snippets, `Pager`), "Search" in the public header. Checks:
  `-Dmodule=common|content|forum|app`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`,
  `test` (585), `build` with the bundle check green. Hand-over: `ThreadSearch`/`ThreadSearchRequest` to FRM-11.
- CMS-14 Reading progress: A content `reading_progress` (`V202612120900`), `MyReadingProgress` with `markPostRead`
  (`PUT`, Published only, `ON CONFLICT DO NOTHING`), `markPostUnread` (`DELETE`) and `listMyReadingProgress` (`seriesSlug`,
  `postId`, newest first, Published only) under `/api/v1/me/reading-progress`, `PublicPost.id`, exporter section
  `reading_progress` and `content.account-deletion` deleting the rows (d33); C `ReadMarker` after the body on the Post
  page (sentinel, one `PUT` per page view, button with `aria-pressed`) and CMS-04's Series progress slots. Checks:
  `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (580), `build`
  with the bundle check green.
- CMS-15 Draft preview: A content `preview_tokens` (`V202612121400`, hash only, foreign key to the pinned Revision),
  `sharePostPreview` (`POST_WRITE`, own post or `POST_PUBLISH`, post row lock, the newest equal Revision or a new
  `PREVIEW` one, earlier tokens of the post deleted, audit `post.preview-shared`), public `readPostPreview`
  (`PREVIEW_NOT_FOUND` for unknown, expired and replaced, `X-Robots-Tag`, `no-store`, `no-referrer` on every answer);
  C "Share preview" dialog on `PostEditorPage`, `/preview` (`features/preview`, public chunk, robots meta while mounted).
  Checks: `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`
  (586), `build` with the bundle check green. Docs to apply: the §6.4 audit row (spec §7).
- NTF-08 Template editor (built on `feat/phase-2/notification-group-j3zerq`): A notification `TemplateCheck` rules beyond
  the allowlist (links in both bodies, no active content, sizes, one-line subject), `UnsavedTemplateRenderer`,
  `notification.emailtemplate` with the four `/api/v1/admin/email-templates` endpoints (`TEMPLATE_EDIT`,
  `TEMPLATE_VERSION_CONFLICT`, audit `email-template.updated`); C `/admin/email-templates` and its editor. Checks:
  `-Dmodule=notification`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (421),
  `build` with the bundle check green.
- NTF-07 Newsletter issues (built on `feat/phase-2/notification-group-j3zerq`): A notification `newsletter_issues` and
  `newsletter_sends` (`V202612111400`), the `NEWSLETTER_ISSUE` seed (`V202612111401`), `TemplateCheck` allows
  `th:utext="${bodyHtml}"` only (d52), `notification.newsletterissue` with the eight `/api/v1/admin/newsletter/issues`
  endpoints (`NEWSLETTER_SEND`, six new codes, audit `newsletter.sent`), job `notification.newsletter-sender` within the
  daily cap, the subscriber scope's unsubscribe effect (hand-over from NTF-04/NTF-06); C `/admin/newsletter`, `/new`,
  `/:id`. Checks: `-Dmodule=notification`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`,
  `test` (475), `build` with the bundle check green.
- FRM-07 Accepted answer (built in parallel on `feat/phase-2/forum-group-x988am`, worktree per feature, squash-merged in
  order): A forum `V202612111800` (`threads_accepted_reply_fk`, `ON DELETE SET NULL`), `AcceptAnswers` (`acceptAnswer`,
  `clearAcceptedAnswer`, `409 NOT_A_QA_CATEGORY`, row lock instead of `@Version`, audit `thread.answer-changed`),
  `forum.answer.accepted` v1 with `replyNumber`, `acceptedAnswer` on the thread view; B notification
  `notification.answer-accepted` → `ANSWER_ACCEPTED`; C accept button, `AcceptedAnswer` block. Checks:
  `-Dmodule=forum|notification`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`
  (451), `build` with the bundle check green.
- CMS-11 Sitemap and robots: B `common.sitemap` (`SitemapEntry`, keyset `SitemapPage` of at most 1 000),
  `content.facade.ContentSitemap` (Published Posts, every Series, Topics with a Published Post, site pages, newest
  changes) and `forum.facade.ForumSitemap` (Categories, visible Threads by newest activity); A app `app.seo`
  `SitemapWriter` (sitemaps.org 0.9 `urlset`, JDK stream writer, absolute escaped `<loc>`, `<lastmod>` in UTC seconds,
  cap `platform.seo.sitemap-max-urls`), `@Hidden` `SitemapController` (`/sitemap.xml`, `/sitemap-index.xml` → `301`)
  and `RobotsController` (beta: `Disallow: /`; otherwise `/api/`, `/admin`, `/journal`, `/account`, `/preview` and the
  sitemap line, d43, d56); D Caddy `/sitemap-index.xml`, Vite proxy for the three paths. No migration. Checks:
  `-Dmodule=app|content|forum|common`, `spotless:check`; frontend `format:check`, `lint`, `typecheck`, `test` (601),
  `build` with the bundle check green; `caddy adapt` of the Caddyfile.
- FRM-05 @mentions: A `common.html` mention links (FORUM policy, `MentionMarkup`), forum `mentions`
  (`V202612121000`), `forum.mention.Mentions` (link on save, at most 10, never the author, Muted left out of the event,
  edits add and remove rows), `forum.member.mentioned` v1, mentioned ids passed to `RecipientPicker`, erasure; B
  identity `MemberDirectory.findByHandles`, `GET /api/v1/public/members?prefix=` (`suggestMembers`); B2 notification
  `notification.mention` → `MENTION`; C `@` list in the forum editor (`@tiptap/suggestion` 3.35.2), mention links in
  `RichTextView`. Checks: `-Dmodule=forum|identity|notification|common|app|content|admin`, `spotless:check`,
  `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (646), `build` with the bundle check green.
  Hand-overs: `Mentions.record` on approval to FRM-14, `findByHandles` to FRM-13. Docs to apply: the §6.4
  `identity.user.deleted` row (spec §7).
- NTF-05 Digests (built on `feat/phase-2/notification-group-j3zerq`): A notification `digest_settings` and `digest_runs`
  (`V202612120700`), the `NOTIFY_DIGEST` seed (`V202612120701`), `TemplateCheck` allows the `items` loop only (d52),
  `notification.digest` with job `notification.digests` (daily and weekly, once per Member and period) and
  `/api/v1/me/digest-settings`; B identity `MemberContacts.verifiedMembers`; content `PostDirectory.findPublishedBetween`;
  C the digest frequency on `/account/preferences`. Checks: `-Dmodule=notification`, `-Dmodule=identity`,
  `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (636), `build`
  with the bundle check green.
- FRM-08 Pin, lock, move, hide (forum group branch): A forum `V202612111900` (two partial indexes), package
  `forum.moderation`: `ModerateThreads` (`setThreadPin`, `setThreadLock`, `moveThread`, `hideThread`, `restoreThread`,
  `hideReply`, `restoreReply`, `FORUM_MODERATE`) under `/api/v1/admin/forum/threads/{number}`, `ForumModeration`
  (`lock(threadId, locked, actor)` for CMS-08, `hide`/`restore(target, actor)` for FRM-12), audit `thread.*`/`reply.*`,
  hidden items left out of every public read and flagged `hidden` for a Moderator's bearer read; hiding the accepted
  reply clears it (FRM-07); the moderation response carries the accepted answer (`AcceptedAnswerViews`); C
  `ModeratorMenu` toolbar, move and hide dialogs, "Hidden" banners (`forum-write` chunk). New codes `ALREADY_HIDDEN`,
  `NOT_HIDDEN`, `SAME_CATEGORY`, `SYSTEM_CATEGORY_PROTECTED`. Checks: `-Dmodule=forum`, `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test`, `build` with the bundle check green.
- CMS-08 Discussion thread per post: B forum `forum.discussion` (`PostDiscussions`, subscriber `forum.post-discussion` on
  `content.post.published`/`unpublished`/`slug-changed`: one system thread per post in "Blog discussions" through
  `ThreadStore.insertDiscussion` with `ON CONFLICT (post_id) DO NOTHING`, the author Watching through
  `Subscriptions.watch`, lock/unlock through `ForumModeration.lock` as `system`, relink without "edited" marker),
  `ThreadContent.discussion`, `Thread.startDiscussion`/`rewriteFirstPost`, `V202612120300` (title check 1–120 for a
  Discussion thread), `ThreadDirectory.discussionOf`; common FORUM policy keeps `/posts/<slug>/` links; A content
  `GET /api/v1/public/posts/{slug}/discussion` (`viewPostDiscussion`, `{thread: null}` until created or while hidden,
  `404` for any slug but a Published Post's current one); C `DiscussionPanel` and `relativeTime` in `features/blog`.
  Checks: `-Dmodule=forum|content|common|notification`, `spotless:check`, `gen-api.sh`; frontend `format:check`,
  `lint`, `typecheck`, `test` (671), `build` with the bundle check green.
- FRM-06 Reactions (forum group branch): A forum `V202612112300` (`forum.reactions`, key = target type, target, member,
  kind), package `forum.reaction`: `ManageReactions` (`toggleThreadReaction`, `toggleReplyReaction`; delete, else insert
  `ON CONFLICT DO NOTHING`), `PostReactions` (one grouped count and one own-kinds query per page), `reactions: {counts,
  mine}` on the thread and reply views (also on FRM-07's and FRM-08's answers), `sort=top` with `period`
  (`week|month|year|all`, pins left out of `top`), data export `reactions`; C `ReactionBar` (optimistic toggle,
  rollback), Top tab with a period select. New code `OWN_POST_REACTION`. Checks: `-Dmodule=forum` (219 unit, 105
  integration tests), `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (550),
  `build` with the bundle check green.
- FRM-02 Tags (forum group branch): A forum `V202612120500` (`forum.tags`, `forum.thread_tags`), package `forum.tag`
  (`listTags`, `createTag`, `renameTag`, `deleteTag`, `FORUM_MODERATE`, audit `tag.created`/`tag.renamed`/`tag.deleted`,
  `TAG_NOT_FOUND`, `TAG_SLUG_TAKEN`), `tagIds` (at most 3) on thread start and edit, `tags` on list items and the thread
  view, the `tag` filter combined with category and sort; C `TagPicker` (`forum-write`), `TagChips`,
  `/forum/tag/<slug>` (`TagThreadsPage`), the tag filter on category pages, `/admin/forum/tags` (`TagsAdminPage`).
  Checks: `-Dmodule=forum`, `spotless:check`, `gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`,
  `build` with the bundle check green.
- FRM-15 Read tracking (forum group branch): A forum `V202612120600` (`forum.read_states`, `forum.member_activity`),
  package `forum.readtracking`: `ReadTracking` (`markThreadSeen` under `POST /api/v1/forum/threads/{number}/seen`,
  monotonic upsert, the visit day and the 60-second Reading minute), `readState` on list items (one grouped query per
  page, beside FRM-02's tags) and `firstUnread` on the thread view (also on a Moderator's read of a hidden thread), the
  author's position on thread start and reply, erasure and data export `activity`/`readThreads` (beside FRM-06's
  `reactions`); C `UnreadBadge`, `JumpToUnreadLink`, the thread header's "Jump to first unread", `useThreadSeen` in
  `ReplyList`. No new code. Checks: `-Dmodule=forum` (265 unit, 139 integration tests), `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (585), `build` with the bundle check green.
- FRM-09 Edit history (forum group branch): A forum `V202612121500` (`forum.reply_revisions`), package
  `forum.history`: `EditHistory` (the replaced title and body kept in the edit's transaction for an edit more than five
  minutes after `created_at`, the reply's revisions deleted with it), `ReadEditHistory` (`listThreadRevisions`,
  `listReplyRevisions`, author or `FORUM_MODERATE`, otherwise `404`), `edited_at` set only past the five minutes, beside
  FRM-02's tags, FRM-06's reactions and FRM-15's read positions in `ManageThreads` / `ManageReplies`; C `EditedMarker`
  (public) beside the post date and the accepted-answer tag, `HistoryDialog` (`forum-write`, beside FRM-08's moderation
  tools). No new code. Checks: `-Dmodule=forum` (283 unit, 149 integration tests), `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (591), `build` with the bundle check green.
- Close 2b and 2c (cloud machine): image built with a proxy-aware Dockerfile copy outside the repository (the plain one
  cannot download here), compose `app` profile and production compose up and down, deploy checks green, Playwright not
  run (no browser); end-to-end §6 against Caddy: 127 checks passed, one fix (deleted member label on replies,
  `AuthorName`), LOCAL_DEVELOPMENT key command fixed; DATABASE, ARCHITECTURE §3.2, LOCAL_DEVELOPMENT Machines updated,
  FRM-06 criteria ticked; §9 drafted with open items.
