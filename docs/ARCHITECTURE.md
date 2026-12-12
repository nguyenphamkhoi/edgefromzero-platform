# EdgeFromZero platform — Architecture

> One Spring Boot modular monolith and one React single-page application: a blog, a community forum and a private trading
> journal, on one small VPS behind Cloudflare. Decisions are in [`adr/`](adr/README.md); the schema in
> [`DATABASE.md`](DATABASE.md); the features and phases in [`FEATURES.md`](FEATURES.md); the server runbook in
> [`DEPLOYMENT.md`](DEPLOYMENT.md).

## Contents

1. Overview · 2. Tech stack · 3. Modules · 4. Repository layout · 5. Inside a module · 6. Communication between modules ·
7. Security and the auth flow · 8. Frontend · 9. Files and images · 10. Deployment · 11. Scheduled jobs · 12. Monthly cost ·
13. Non-functional targets and observability

## 1. Overview

```mermaid
flowchart LR
  browser["Browser<br/>(React SPA)"] -->|HTTPS| cf["Cloudflare<br/>(DNS, proxy, TLS)"]
  cf -->|"HTTPS, Origin CA cert<br/>443 open to Cloudflare IPs only"| caddy
  subgraph vps["VPS 2 vCPU / 4 GB (Docker Compose)"]
    caddy["Caddy<br/>static SPA, /media, reverse proxy"] -->|/api, /rss.xml, sitemap,<br/>OG pages| app["app<br/>Spring Boot modular monolith"]
    app --> pg[("PostgreSQL 16<br/>one schema per module")]
    app --> disk[("uploads volume<br/>public/ and private/")]
    caddy --> disk
  end
  app -->|SMTP| resend["Resend<br/>(email)"]
  backup["backup job"] -->|nightly pg_dump + uploads| r2["Cloudflare R2"]
  pg --- backup
  gh["GitHub Actions"] -->|image| ghcr["GHCR"]
  gh -->|deploy over SSH| vps
```

- **Guests** read the blog and the forum, subscribe to the newsletter, and share links (Open Graph previews).
- **Members** register, reply, react, subscribe to threads, and keep a **private trading journal** that nobody else can
  read, administrators included.
- **Staff** (Author, Moderator, Administrator) write posts, moderate the forum and run the site.
- The current static blog (`edgefromzero.dev`, Cloudflare Pages) stays live until Phase 4 moves the domain to the VPS
  ([ADR 0021](adr/0021-the-static-blog-stays-live-until-the-cut-over.md)). The platform runs at `beta.edgefromzero.com`
  from Phase 1.

## 2. Tech stack

Taken from EduMng ([ADR 0002](adr/0002-stack-carried-over-from-edumng.md)). Nothing outside this table is added without the
owner's approval (CODING_RULES → Do not); a question goes to [`WAITING_ON_USER.md`](WAITING_ON_USER.md).

| Area | Choice |
|---|---|
| Language, framework | Java 21, Spring Boot 3.5 (web, validation, data JPA, security, OAuth2 resource server and OAuth2 client, mail, actuator) |
| Database | PostgreSQL 16, Flyway (one history per module schema), Hibernate `ddl-auto: validate` |
| Mapping, validation | By hand into response records (MapStruct approved, not used: Phase 2 decision 6), Bean Validation |
| Tokens | JWT RS256 issued in-house with Nimbus JOSE (part of Spring Security) |
| Rich text | TipTap (frontend editor), jsoup allowlist sanitizer (backend); jsoup also parses MT5 HTML reports and the old site's HTML |
| Email | Spring Mail over SMTP, Thymeleaf engine for templates stored in the database |
| Jobs | `@Scheduled` + ShedLock (JDBC lock table per module schema) |
| API docs, types | springdoc-openapi (local only), openapi-typescript for the frontend types |
| Tests | JUnit 5, AssertJ, Mockito, Testcontainers (PostgreSQL), ArchUnit, JaCoCo; Vitest + Testing Library, Playwright |
| Build | Maven wrapper, Spotless (formatting); pnpm through corepack, ESLint, Prettier, TypeScript strict |
| Frontend | React 18, Vite, TanStack Query, Zustand, React Router, react-hook-form + zod, Ant Design (with dayjs), axios |
| OCR | the `tesseract` command-line tool inside the app container ([ADR 0019](adr/0019-chart-image-reader-port-with-local-ocr.md)) |
| Runtime | Docker Compose: Caddy 2, the app image, PostgreSQL 16; GitHub Actions, GHCR |
| Outside services | Cloudflare (DNS, proxy, R2 backups), Resend (SMTP), Google and GitHub (OAuth login) |

**Versions built in Phase 1:** Java 21 (Temurin), Spring Boot 3.5.16, PostgreSQL 16.4 (`postgres:16.4-alpine`), Flyway and
Testcontainers as managed by the Boot BOM, ShedLock 7.10.1, springdoc-openapi 2.8.17, ArchUnit 1.5.1, Spotless 3.10.3;
Node 22 (image `node:22.12.0`, pnpm 9.15.9 through corepack 0.31.0), React 18, Vite 8, Ant Design 6, TanStack Query 5,
React Router 7, Zustand 5, react-hook-form 7, zod 4, axios 1, Vitest 5, Playwright 1.65, TypeScript 5.9; Caddy 2.8.4,
Mailpit 1.20. Phase 2 adds jsoup 1.24.1 (the HTML sanitizer `common.html.HtmlSanitizer`, CMS-01). In the table but not
in `pom.xml`: MapStruct, which stays out: results are mapped by hand into response records, which are small, and a processor added in parallel
worktrees conflicts in `pom.xml` (Phase 2 decision 6). Phase 1 reads and writes with Spring's
`JdbcTemplate` and Flyway; `spring-boot-starter-data-jpa` is in the `pom.xml` but no entity exists yet, so `ddl-auto:
validate` validates nothing until Phase 2's aggregates. Thymeleaf renders the account email templates.

**Not used** ([ADR 0003](adr/0003-dropped-infrastructure.md)): RabbitMQ, Redis, Azure Blob, Jaeger / OpenTelemetry export,
an API gateway, Kubernetes, server-side rendering, Lombok, Spring Modulith, a chart library, a syntax-highlighting library,
a QR-code library.

## 3. Modules

One deployable application, six business modules, each owning one PostgreSQL schema of the database `platform`
([ADR 0001](adr/0001-one-modular-monolith-with-six-modules.md)).

| Module | Package | Schema | Owns |
|---|---|---|---|
| identity | `com.edgefromzero.identity` | `identity` | Accounts, credentials, OAuth links, roles, sessions (refresh-token families), single-use tokens, TOTP, signing keys, attempt counters, trust levels, bans and mutes, data exports, account deletion |
| content | `com.edgefromzero.content` | `content` | Posts, revisions, series and lessons, topics, kinds, the redirect table, view counts, reading progress, post images, RSS |
| forum | `com.edgefromzero.forum` | `forum` | Categories, tags, threads, replies, edit history, reactions, accepted answers, subscriptions, mentions, reports and the moderation queue, anti-spam rules |
| journal | `com.edgefromzero.journal` | `journal` | Trading accounts, instruments, setups, trades and fills, plans and reviews, screenshots, mistakes, checklists, imports, analytics, weekly reviews, rule alerts, shared trades |
| notification | `com.edgefromzero.notification` | `notification` | In-app notifications, email templates and deliveries, preferences, digests, newsletter subscribers and issues |
| admin | `com.edgefromzero.admin` | `admin` | Audit log, site settings, the admin dashboard (composed from the other modules' facades) |

Two packages hold no business logic:

- `com.edgefromzero.common`: outbox, inbox and in-process delivery, error handling, security configuration, the
  `FileStorage` port and its local-disk adapter, image re-encoding, the HTML sanitizer, the request rate limiter, the
  `CaptchaVerifier` port, `Clock` and ids, and the search snippet segments (`common.search.Snippets`, CMS-09). It
  depends on no module.
- `com.edgefromzero.app`: the application class and the cross-module web concerns that serve the SPA: `sitemap.xml`,
  `robots.txt`, Open Graph injection into `index.html`, and the search endpoint that combines posts and forum threads
  (Phase 2 plan, decision 24). It may use module facades; no module depends on it.

### 3.1 Boundary rules

| # | Rule | Enforced by |
|---|---|---|
| B1 | A module owns one schema. Every SQL statement and every `@Table` names its schema (`forum.threads`); the connection's `search_path` is `public`, which holds no table, so a name without a schema fails at once | Integration tests; `ModuleSqlBoundaryTest` (no other module's schema in a module's SQL and migrations) |
| B2 | A module uses another only through `com.edgefromzero.<other>.facade` (interfaces and records), for a read that needs an immediate answer | ArchUnit `ModuleBoundaryTest` |
| B3 | A change in one module that causes a change in another goes through an event: outbox row in the producer's schema, delivered after the commit, subscriber idempotent through its inbox. Never one transaction that writes two modules' tables | `ModuleSqlBoundaryTest`; review |
| B4 | Data of another module shown on a page (author names, avatars, post titles) is read through its facade in **one batched call per page** (`MemberDirectory.find(Set<UUID>)`). A local copy fed by events exists only when a query must filter or sort by the other module's data | Review |
| B5 | `common` holds no business logic and depends on no module; no module depends on `app` | ArchUnit |
| B6 | Inside a module: package by feature, `<feature>/{api,application,domain,infrastructure}`; `domain` imports no Spring Web, JPA implementation or messaging class | ArchUnit `ArchitectureTest` per module |
| B7 | The journal's data leaves the journal module only through the owner's own requests, the owner's data export, and the anonymised projection of a Shared trade | Review; a test per facade method |

### 3.2 Roles and permissions

Four fixed roles, combinable on one account; authorisation in the code is by permission (`@PreAuthorize("hasAuthority(…)")`)
on application services. The role → permission map is code (`identity` `RolePermissions`), not a table: four roles never
change at runtime.

| Role | Has, besides what a Member has |
|---|---|
| MEMBER | Every registered account: profile, forum participation (within trust-level limits), own journal, own notifications |
| AUTHOR | Write posts and series, submit for review, upload post images, see the admin dashboard |
| MODERATOR | Moderation queue (reports and posts waiting for approval), hide and restore threads and replies, pin, lock, move threads, forum tags, mute members, see reports, see the admin dashboard |
| ADMIN | Everything: review and publish posts, manage users and roles, ban, site settings, forum categories and tags, audit log, newsletter, redirects, email templates, email and event health, the Old site's post and subscriber imports (MIG-01, MIG-04) |

Staff roles (AUTHOR, MODERATOR, ADMIN) must have two-factor authentication on (§7). Nobody, an Administrator included,
can read another account's journal.

## 4. Repository layout

```text
edgefromzero-platform/
├── backend/                     # one Maven module: pom.xml, mvnw, Dockerfile
│   ├── src/main/java/com/edgefromzero/
│   │   ├── common/              # no business logic (§3)
│   │   ├── identity/ content/ forum/ journal/ notification/ admin/
│   │   │   └── facade/          # what other modules may call: interfaces and records
│   │   └── app/                 # PlatformApplication, sitemap, robots, Open Graph injection
│   ├── src/main/resources/
│   │   ├── application.yml      # one configuration; module settings under platform.<module>.*
│   │   ├── db/migration/<module>/   # one Flyway history per schema
│   │   └── email-templates/     # seed source of notification.email_templates
│   └── src/test/java/…          # unit, integration (Testcontainers), ArchUnit
├── frontend/                    # React SPA: package.json, vite.config.ts, src/, openapi/ (generated, ignored)
├── deploy/
│   ├── compose.yml              # local: postgres, mailpit; profile app: the app image and Caddy
│   ├── prod/                    # compose.prod.yml, Caddyfile, old-site-redirects.caddy, .env.example, deploy.sh,
│   │                            #   cloudflare-ips.sh; test/: check-old-paths.sh, check-launch.sh
│   ├── backup/                  # Dockerfile (postgres client, curl, openssl), backup.sh, restore-test.sh
│   └── e2e/                     # compose.e2e.yml, e2e.env, stack.sh: the Launch stack (MIG-05)
├── scripts/                     # gen-api.sh; import-blog.sh, compare-urls.sh, check-cutover.sh (Phase 4, Node, `node --test`)
├── .github/workflows/           # ci.yml, deploy.yml
├── docs/
└── README.md
```

## 5. Inside a module

```text
com.edgefromzero.forum
├── facade/                       # ForumActivity, ThreadDirectory … (interfaces + records); implemented in infrastructure
├── thread/
│   ├── api/                      # ThreadController, request and response records (mapped by hand)
│   ├── application/              # ThreadService (@Transactional, @PreAuthorize, data-level checks)
│   ├── domain/                   # Thread aggregate, ThreadStatus, rules; no Spring Web, no JPA implementation
│   └── infrastructure/           # ThreadRepository (Spring Data), facade implementations, event subscribers
├── reply/ … report/ …
└── ForumModuleConfig.java        # Flyway history, settings
```

- Controllers are thin: validate, call one application method, map the result. Entities never leave the module.
- An event subscriber lives in `infrastructure`, calls one application method, and checks its inbox first.
- Errors are `BusinessException` subclasses with an `ErrorCode`, rendered as RFC 7807 `ProblemDetail` with `code`.

## 6. Communication between modules

### 6.1 Facades (synchronous reads)

A facade is a small published interface: `identity.facade.MemberDirectory` (display name, handle, avatar, trust level,
roles, mute state of a set of accounts), `identity.facade.MemberContacts` (email addresses of verified, live, unbanned
accounts, for notification emails only, [ADR 0031](adr/0031-notifications-producers-name-recipients-addresses-through-identity.md)),
`content.facade.PostDirectory` (published posts by slug or id, redirects, for the forum link, digests, the newsletter
and the Open Graph page), `content.facade.PostSearch`, `forum.facade.ForumActivity` (counts per member for trust levels
and profiles), `forum.facade.ThreadDirectory`, `forum.facade.ThreadSearch`, `admin.facade.SiteSettings` (validated,
cached settings), one read-only statistics facade per module for the dashboard, and one `PersonalDataExporter` per module
for the data export. A facade call runs in the caller's thread and transaction, reads only, and never writes.

Methods planned in Phase 2, each built by the feature named (the earliest wave that needs it):

| Facade | Methods | Built by |
|---|---|---|
| `identity.facade.MemberDirectory` | `find(Set<UUID>)` → handle, display name, avatar URL, trust level, roles (names), end of the active Mute (`mutedUntil`), live accounts only (a deleted id is absent), at most 500 ids, built (CMS-01); `findByHandles(Set<String>)` → the same `Member` by lower-case handle (live accounts, also banned or muted; at most 500 handles), built (FRM-05); `staffWith(role name)` (`"MODERATOR"`, `"ADMIN"`) → ids of live (`status <> 'DELETED'`), unbanned holders of the role, built (FRM-12) | CMS-01; FRM-05; FRM-12 |
| `identity.facade.MemberContacts` | `emailsOf(Set<UUID>)` → address by id of `ACTIVE` accounts with a verified email and no active Ban (≤ 500 ids), built (NTF-01); `verifiedMembers(afterId, limit)` → id and address pages in id order, same exclusions (built by NTF-05) | NTF-01 (slice B, for NTF-04 and NTF-06 in wave 2); NTF-05 |
| `identity.facade.MemberStats` | `counts()` → accounts not `DELETED` and those created in the last 7 days by the `Clock`; `DASHBOARD_VIEW`; built (ADM-03) | ADM-03 |
| `content.facade.PostDirectory` | `findPublishedByIds`, `findPublishedBySlug` → id, slug, title, excerpt, kind, error text, cover key and alt, author id, `publishedAt`, `updatedContentAt`; `resolveRedirect(path)`; `findPublishedBetween(from, to, limit)` → the newest Posts of a period and their count (built by NTF-05) | CMS-02; CMS-06; NTF-05 |
| `content.facade.PostSearch` | `search(query, page, size)` → `PostHits(items, total)`: slug, display title, kind, excerpt, `publishedAt`, snippet segments of Published Posts, a Gotcha whose Error text contains the query first, then `ts_rank_cd`, built (CMS-09) | CMS-09 |
| `content.facade.ContentSitemap` | `newestPostChange()`, `newestGotchaChange()`, `sitePages()`, and keyset pages (`common.sitemap.SitemapPage`, at most 1 000, by slug) of `SitemapEntry(path, lastModified)` for Published Posts, every Series and Topics with a Published Post; reads only, built (CMS-11) | CMS-11 |
| `content.facade.PostStats` | `counts()` → `PostCounts` per status, `views(from, to)` → Views of the UTC days, both included; `DASHBOARD_VIEW`; built (CMS-13) | CMS-13 |
| `forum.facade.ThreadDirectory` | `byNumber(long)`, `byId(UUID)` (visible threads); `discussionOf(postId)` | FRM-03; CMS-08 |
| `forum.facade.ThreadSearch` | `search(ThreadSearchRequest, page, size)` → `ThreadHits(items, total)`: number, slug, title, Category slug and name, reply count, solved, `lastReplyAt`, snippet segments of visible Threads (title and first post), built (CMS-09); the Thread's Tags (`ThreadHitTag` slug and name, FRM-02); `ThreadSearchRequest(q, categorySlug, tagSlug, solved)` filters by Category slug, Tag slug and `solved` `ANY`/`ONLY` (an Accepted answer)/`FIRST` (Solved Threads ordered first), combined with AND, an unknown slug matches nothing, built (FRM-11, d50) | CMS-09; FRM-11 |
| `forum.facade.ReportTargets` | `threadOf(targetType, targetId)` → the Thread's title, number and slug, the Reply's number, the visibility and the author of a reported Thread or Reply, whatever its status (hidden, deleted); for the notification titles and links of FRM-12's subscribers, built (FRM-12) | FRM-12 (consumer notification) |
| `forum.facade.ForumSitemap` | `newestActivity()`, keyset pages of `SitemapEntry` for Categories (by slug) and visible, not deleted Threads (newest activity first); reads only, built (CMS-11) | CMS-11 |
| `forum.facade.ForumActivity` | `activityOf(Set<UUID>)` (at most 500 ids) → `MemberActivity` per id (zeros for none): threads, replies, reactions received, accepted answers (visible posts in visible Threads, counted by query), upheld reports (Report decisions), visit data; read only, no permission, six queries per call; built (FRM-13) | FRM-13 (consumer IDN-15) |
| `forum.facade.ForumStats` | `lastSevenDays()` → visible, not deleted Threads and Replies created in the last 7 days; `DASHBOARD_VIEW`; built (ADM-03); `openReports()` → `forum.reports` rows with `status = 'OPEN'`; `MODERATION_QUEUE`; open Reports, built (ADM-03) | ADM-03; FRM-12 |
| `notification.facade.EmailStats` | `counts()` → `sentToday` (Daily cap count of the UTC day), `dailyLimit` (`MAIL_DAILY_LIMIT`), `failed` deliveries; `EMAIL_HEALTH`; built (ADM-03) | ADM-03 |
| `admin.facade.SiteSettings` | `get(SettingKey<T>)` with the defaults of `SiteSettingKeys`, built (ADM-05); `SiteProperties.beta()` (`platform.site.beta`, `SITE_BETA`) | ADM-05 |

Methods planned in Phase 3 ([phase plan](features/phase-3/README.md)); new interfaces, so Phase 2's facades stay
untouched:

| Facade | Methods | Built by |
|---|---|---|
| `identity.facade.MemberTimeZones` | `of(Set<UUID>)` → `ZoneId` by id from the profile's time zone (none, unknown or deleted → UTC), at most 500 ids; reads only | JRN-13 |
| `forum.facade.SharedTradeThreads` | `threadsOf(Set<UUID> shareIds)` → number and slug of the visible Thread of each Shared trade | JRN-15 |
| `journal.facade.SharedTradeView` | `find(shareId)` → owner id, title, body HTML and status of the stored anonymised projection; the only facade method that returns journal data (ADR 0024, [ADR 0032](adr/0032-a-shared-trade-is-rendered-by-the-journal-and-posted-as-is.md)) | JRN-15 |

Methods planned in Phase 4 ([phase plan](features/phase-4/README.md)); new interfaces, so the existing facades stay
untouched:

| Facade | Methods | Built by |
|---|---|---|
| `content.facade.SeriesDirectory` | `findPublished(slug)` → title, description and the count of Published Lessons of a Series (absent when unknown or without a Published Lesson), for the head tags of `/series/<slug>/` ([ADR 0034](adr/0034-head-tags-for-every-public-page-of-the-old-sitemap.md)); reads only, one query, built (MIG-03) | MIG-03 |
| `content.facade.TopicDirectory` | `findBySlug(slug)` → the Topic's Slug and name (every stored Topic, as its public page), for the head tags of `/topics/<slug>/`; reads only, one query, built (MIG-03) | MIG-03 |
| `content.facade.SitePageDirectory` | `findTitle(slug)` → the title of the Site page `about`, `privacy` or `terms`, for the head tags of `/about/`, `/privacy/`, `/terms/`; reads only, one query, built (MIG-03) | MIG-03 |

The journal also reads `content.facade.PostDirectory.findPublishedByIds` (the lesson link of a Review, JRN-08) and
`identity.facade.MemberDirectory.find` (the Mute check before a share, JRN-15).

`common.event.DeadLetters` (infrastructure in `common`, not a facade) lists, counts, re-drives and discards the Dead
letters of the six schemas for ADM-06 and ADM-03. A re-drive or a discard is one transaction on the Dead letter's own
schema: the conditional update (or delete) and its audit entry, published through that schema's outbox as
`<module>.audit.recorded`; the admin module writes nothing in that transaction, so no transaction spans two modules'
tables (B3; Phase 2 plan decision 49).

### 6.2 Events (asynchronous changes)

[ADR 0004](adr/0004-in-process-events-through-a-transactional-outbox.md), the design EduMng's monolith runs in production
form:

1. The producer writes the business change and an `<module>.outbox_events` row in **one** transaction
   (`OutboxPublisher`).
2. The in-process relay (every second, per schema, 100 due rows, `FOR UPDATE SKIP LOCKED`) calls every subscriber whose
   pattern matches the event type. Subscribers are methods annotated `@EventSubscriber(name, patterns)`; each runs in its
   own transaction, outside the relay's.
3. A subscriber starts with its inbox check (`<module>.inbox_events`, unique on event id + subscriber name), so a second
   delivery has no effect.
4. All subscribers succeeded: the row is `PUBLISHED` (a sensitive event, one that carries a single-use link or an email
   address ([ADR 0025](adr/0025-account-email-events-carry-the-recipient-and-are-sensitive.md)), is deleted).
   An `IllegalArgumentException` (contract error): a dead letter at once. Another failure: the row stays `PENDING` with a
   backoff (1 s doubling to 5 min); after 3 failed rounds the failing subscriber gets a dead letter
   (`<module>.event_dead_letters`), re-driven by setting its status to `REDRIVE`.

### 6.3 Envelope

`{ eventId (UUID v7), type "<module>.<aggregate>.<past-tense-verb>", version, occurredAt, producer, payload }`. A payload
holds ids and the facts a subscriber needs; text a person typed travels only where the event is the point of the feature
(none in this catalog: a subscriber that needs text reads it through the facade). A payload change that breaks
subscribers raises `version`.

### 6.4 Event catalog (initial; the phases complete it)

| Event | Producer | Subscribers | Purpose |
|---|---|---|---|
| `identity.user.registered` (v1) | identity | none in Phase 1 | A guest registered, or a first OAuth login created the account (IDN-08). Payload: `userId`, `handle` (no welcome email, plan decision 34) |
| `identity.user.verification-requested` (sensitive, v1) | identity | notification (`notification.registration-verification-email`: `sendNow` of `ACCOUNT_VERIFY_EMAIL`) | Email with the verification link. Payload: `userId`, `email`, `displayName`, `link` (`APP_PUBLIC_URL/verify-email#token=<raw>`), `expiresAt`; published by IDN-01 on registration and by IDN-02 on a resend |
| `identity.user.registration-repeated` (sensitive, v1) | identity | notification (`notification.registration-repeated-email`: `sendNow` of `ACCOUNT_ALREADY_REGISTERED`) | "You already have an account" email, sent when a registration, or an email-change request of IDN-07, names an address that has an account. Payload: `userId` (the existing account), `email`, `displayName` |
| `identity.user.email-change-requested` (sensitive, v1) | identity | notification (`notification.email-change-confirm-email`: `sendNow` of `ACCOUNT_EMAIL_CHANGE_CONFIRM` to the new address; `notification.email-change-notice-email`: `sendNow` of `ACCOUNT_EMAIL_CHANGE_NOTICE` to the old address) | Email with the confirm link to the new address and a notice, with the masked new address, to the old one. Payload: `userId`, `oldEmail`, `newEmail`, `displayName`, `link` (`APP_PUBLIC_URL/confirm-email-change#token=<raw>`), `expiresAt` (24 hours); published by IDN-07 only when no other live account holds the new address |
| `identity.user.password-reset-requested` (sensitive, v1) | identity | notification (`notification.password-reset-email`: `sendNow` of `ACCOUNT_RESET_PASSWORD`) | Email with the reset link. Payload: `userId`, `email`, `displayName`, `link` (`APP_PUBLIC_URL/reset-password#token=<raw>`), `expiresAt` (30 minutes); published by IDN-06 |
| `identity.user.invited` (sensitive, v1) | identity | notification (`notification.invitation-email`: `sendNow` of `ACCOUNT_INVITATION`) | Email with the set-password link of the bootstrap Administrator. Payload: `userId`, `email`, `link` (`APP_PUBLIC_URL/accept-invitation#token=<raw>`), `expiresAt` (7 days); published by IDN-06 at start-up |
| `identity.user.changed` (v1) | identity | none (the forum reads `MemberDirectory` on every page and write, Phase 2 plan decision 11) | Display name, handle, avatar, roles, trust level, mute or ban changed. Payload: `userId`, `changed` (names of what changed, for example `["roles"]`); published by IDN-10 on a role change (`["roles"]`) by IDN-11 on a profile change (`["displayName","handle","bio","websiteUrl","timeZone","avatar"]`, only the names that changed; one event per request) by IDN-02 when an address is verified and the status becomes `ACTIVE` (`["status"]`) and by IDN-07 when an email change is confirmed (`["email"]`, plus `"status"` when a pending account becomes `ACTIVE`), and by IDN-16 on a mute (`["mute"]`) and when a ban or a mute is lifted (`["ban"]` or `["mute"]`), and by IDN-15 when the nightly job or an Administrator changes a trust level (`["trustLevel"]`) |
| `identity.user.banned` (v1) | identity | notification (`notification.ban-mail-stop`, NTF-04: pending non-account deliveries `DISCARDED`), forum (`forum.ban-pending-posts`, FRM-14: the member's pending-approval posts hidden) | Hide the member's pending content from the queue; stop their emails. Payload: `userId`, `until` (null for a permanent ban); published by IDN-16 in the transaction that inserts the ban and revokes the account's sessions |
| `identity.user.deletion-scheduled` (sensitive, v1) | identity | notification (`notification.deletion-scheduled-email`: `sendNow` of `ACCOUNT_DELETION_SCHEDULED`) | Email "your account will be deleted on <date>; log in before then to cancel". Payload: `userId`, `email`, `displayName`, `timeZone` (null = UTC), `deletionDueAt`, `loginUrl` (`APP_PUBLIC_URL/login`); published by IDN-13 in the transaction that schedules the deletion. Only notification subscribes: the other modules act on `deleted`, after the grace period |
| `identity.user.deleted` (v1) | identity | notification (`notification.account-deletion`: deletes the account's `email_deliveries` and `notifications` (NTF-01); NTF-04, NTF-05, NTF-06 add preferences, digest settings, unsubscribe tokens and the linked subscriber), content (`content.account-deletion`, built by CMS-01: posts kept, their `author_id` → NULL; CMS-14: the account's `reading_progress` rows deleted), forum (`forum.account-deletion`, built by FRM-03: threads kept with their `author_id`, which `MemberDirectory` no longer answers, so they show no author; FRM-10, FRM-12 add the deletion of subscriptions and open reports filed, FRM-15 deletes read states and visit data; FRM-05 deletes the account's `mentions` rows; replies and reactions kept), journal (`journal.account-deletion`, built by JRN-01: unshares every Shared trade first (JRN-15, `journal.trade.unshared`), then deletes every journal row of the account and its private files after the commit; each later feature adds its tables) | Delete or anonymise the module's personal data of the account. Payload: `userId`; published by the job `identity.deletions` (IDN-13) in the transaction that anonymises the account row. Each subscriber checks its inbox and is idempotent |
| `identity.export.ready` (sensitive, v1) | identity | notification (`notification.export-ready-email`: `sendNow` of `ACCOUNT_EXPORT_READY`) | Email with the download link of a data export. Payload: `userId`, `email`, `displayName`, `link` (`APP_PUBLIC_URL/account/export#token=<raw>`), `expiresAt` (24 hours); published by the job `identity.exports` (IDN-12) in the transaction that marks the export `READY`. The verb is "ready" by the spec; with `journal.weekly-review.due` one of the two event types that do not end in a past tense |
| `<module>.audit.recorded` (v1) | every module | admin (`admin.audit-log`: one insert, `event_id` unique) | One audit-log entry. Payload: `actorId` (UUID, null for `system`), `actorLabel` (handle or `system`), `action` (`<aggregate>.<verb>`, e.g. `user.banned`), `targetType`, `targetId`, `ip` (or null), `before`, `after` (JSON objects without secrets, or null), `occurredAt`. Published with `AuditRecorder.record(module, AuditEntry)` in the business transaction. IDN-04 adds the action `session.token-reused` (actor `system`, target `user`/id, `after {sessionId}`); IDN-06 adds `user.password-reset` and `user.invitation-accepted` (actor = the account, `after {status}`) and `user.bootstrapped` (actor `system`, `after {roles, existingAccount}`); IDN-08 adds `user.oauth-linked` (actor and target the member, `after {provider, created}`; `created` is true when the login made the account) and `user.oauth-unlinked` (`before {provider}`); IDN-09 adds `user.totp-enabled` and `user.totp-disabled` (actor and target the member, `before`/`after` `{totp: false|true}`, no secret or code) and `user.recovery-code-used` (actor and target the member, `after {recoveryCodesLeft}`, written by the login that spends a recovery code, in its own transaction after the code is marked used); IDN-07 adds `user.password-changed` (actor = the account, `after {revokedSessions}`) and `user.email-changed` (actor = the account, `after {emailVerified}`, no address); IDN-14 adds `session.revoked` (actor = the member, target `session`/id, `after {device}`); IDN-12 adds `user.data-exported` (actor = the account, `after {exportId}`, written when the ZIP is ready); IDN-16 adds `user.banned`, `user.unbanned`, `user.muted` and `user.unmuted` (actor = the staff member, target `user`/id, `before`/`after` hold the reason and the end of the sanction); ADM-01 adds `user.verification-resent` (actor = the Administrator, target `user`/id), `user.totp-reset` (`before {totp: true}`, `after {totp: false, revokedSessions}`) and writes `session.all-revoked` with the Administrator as actor and `after {revokedSessions}`; IDN-13 adds `user.deletion-requested` (actor = the account, `after {deletionDueAt}`), `user.deletion-cancelled` (actor = the account, written by the login that cancels) and `user.deleted` (actor `system`, `after {status}`, no personal data); FRM-01 adds `category.created`, `category.updated` and `category.deleted` as `forum.audit.recorded` (actor = the Administrator, target `category`/id; `after` holds the slug and every field on creation, `before`/`after` only the changed fields on an edit, `before` every field on a deletion; an edit that changes nothing records nothing); ADM-05 adds `setting.changed` as `admin.audit.recorded`, one per key whose effective value a save changed (actor = the Administrator, target `setting`/key, `before {value}` and `after {value}` with the JSON values; an unchanged key records nothing); FRM-03 adds `thread.edited` as `forum.audit.recorded` when a Moderator edits another member's (or a system) thread (actor = the Moderator, target `thread`/id, `after {number}`, no text); FRM-04 adds `reply.edited` as `forum.audit.recorded` when a Moderator edits another member's reply (actor = the Moderator, target `reply`/id, `after {threadNumber, replyNumber}`, no text); FRM-08 adds `thread.pinned`, `thread.unpinned` (`before`/`after {pinned}`), `thread.locked`, `thread.unlocked` (`before`/`after {locked}`), `thread.moved` (`before`/`after {categoryId}`), `thread.hidden`, `thread.restored`, `reply.hidden` and `reply.restored` (`before`/`after {status}`, a hide's `after` also holds the optional `reason`) as `forum.audit.recorded` (actor = the Moderator, or `system` for CMS-08's lock and FRM-12's automatic hide; target `thread`/id or `reply`/id; a pin or lock that changes nothing records nothing); FRM-12 adds `report.decided` (actor = the Moderator, target `thread`/id, `reply`/id or `user`/id for a Member report, `after {decision, banRequested, closedReports}`, no report text), `thread.deleted` and `reply.deleted` (a Moderator's deletion from the queue: actor = the Moderator, target `thread`/id or `reply`/id, `before {status}`, `after {deleted: true}`) as `forum.audit.recorded`; ADM-06 adds `dead-letter.redriven` and `dead-letter.discarded` as `<module>.audit.recorded` of the Dead letter's own module (actor = the Administrator, target `dead-letter`/id, `after {module, eventType, subscriber}`) and `email-delivery.retried` and `email-delivery.discarded` as `notification.audit.recorded` (target `email-delivery`/id, `before {status}`, `after {status, templateCode}`, no address); CMS-18 adds `page.updated` as `content.audit.recorded` (actor = the Administrator, target `page`/slug, `after {title, bodyLength}` with the length of the sanitized HTML, no body text); CMS-06 adds `post.slug-changed` (actor = the Administrator, target `post`/id, `before {slug}`, `after {slug, redirectsRewritten}`) and `redirect.created`, `redirect.updated`, `redirect.deleted` as `content.audit.recorded` (target `redirect`/id, `fromPath`/`toPath` before and after); CMS-15 adds `post.preview-shared` as `content.audit.recorded` (actor = the Author or Administrator, target `post`/id, `after {revisionNumber, expiresAt}`, no token); NTF-08 adds `email-template.updated` as `notification.audit.recorded` (actor = the Administrator, target `email-template`/code, `before {subject}`, `after {subject, changed}` with the changed field names, no body text); FRM-02 adds `tag.created`, `tag.renamed` and `tag.deleted` as `forum.audit.recorded` (actor = the Moderator, target `tag`/id; `after {slug, name}` on creation, `before {name}`/`after {name}` on a rename, `before {slug, name}` on a deletion; a rename to the same name records nothing); NTF-07 adds `newsletter.sent` as `notification.audit.recorded` (actor = the Administrator, target `newsletter-issue`/id, `after {recipientCount}`, written with the start of the send); FRM-14 adds `thread.approved`, `reply.approved` (`before {status: PENDING_APPROVAL}`, `after {status: VISIBLE}`), `thread.rejected` and `reply.rejected` (`before {status: PENDING_APPROVAL}`, `after {deleted: true}`) as `forum.audit.recorded` (actor = the Moderator, target `thread`/id or `reply`/id, no text); IDN-15 adds `user.trust-level-changed` (actor `system` for the nightly job or the Administrator for an override, target `user`/id, `before`/`after {level, locked}`; an override that changes nothing records nothing); MIG-04 adds `newsletter.imported` as `notification.audit.recorded` (actor = the Administrator, target `newsletter-import`/a new UUID per import, `after {rows, confirmedCreated, unsubscribedCreated, pendingUpgraded, existingUnchanged, skippedUnconfirmed, duplicatesMerged, refusedCount}`, no address; written by the real import only, never by the dry run); MIG-01 adds `post.imported` (actor = the Administrator, target `post`/id, `after {slug, outcome}` with `CREATED`, `UPDATED` or `DRAFTED`) and `series.imported` (target `series`/id, `after {slug, outcome}` with `CREATED` or `UPDATED`) as `content.audit.recorded`, written by the real import only (nothing for `UNCHANGED`, `REFUSED` or a dry run) |
| `content.post.published` (v1) | content (CMS-02; MIG-01's import when an imported post becomes published) | forum (`forum.post-discussion`, CMS-08: create the Discussion thread once per post, or unlock and relink it) | A post became public. Payload: `postId`, `slug`, `firstPublication` (boolean), `publishedAt`; the forum reads the title and excerpt through `PostDirectory`. The catalog's earlier "newsletter draft" and "series followers" purposes have no feature (Phase 2 plan, decision 17) |
| `content.post.unpublished` (v1) | content (CMS-02) | forum (`forum.post-discussion`, CMS-08: lock the thread through FRM-08's lock with the actor `system`, unless the post is Published again by then) | Payload: `postId` |
| `content.post.slug-changed` (v1) | content (CMS-06) | forum (`forum.post-discussion`, CMS-08: rewrite the first post's link) | Published in the transaction that changes the slug and writes the redirect. Payload: `postId`, `oldSlug`, `newSlug` |
| `forum.reply.created` (v1) | forum (FRM-04, in the transaction that creates the reply, never on an edit or a deletion; FRM-10 fills `recipientIds` through `RecipientPicker`, after the reply's Auto-watch; FRM-05 passes the mentioned members to it) | notification (`notification.watched-reply`, FRM-10: `REPLY_IN_WATCHED` with title "<author> replied in <thread title>" and link `/forum/t/<n>/<slug>#reply-<number>`, from one `ThreadDirectory` and one `MemberDirectory` call; nothing for empty `recipientIds` or a thread no longer visible) | Payload: `threadId`, `replyId`, `number`, `authorId`, `recipientIds` (watchers minus the author, Muted watch levels and members mentioned in the reply; [ADR 0031](adr/0031-notifications-producers-name-recipients-addresses-through-identity.md)). A pending-approval reply publishes it only when a Moderator approves it, recipients computed then (FRM-14) |
| `forum.member.mentioned` (v1) | forum (FRM-05, `forum.mention.Mentions.record` in the transaction that saves a thread or reply, also on an edit) | notification (`notification.mention`, FRM-05: `MENTION` with title "<author> mentioned you in <thread title>" and link `/forum/t/<n>/<slug>`, `#reply-<n>` for a reply, from one `ThreadDirectory` and one `MemberDirectory` call; the author is never told) | One event per save of a forum post, only when someone new is mentioned. Payload: `threadId`, `replyId` and `replyNumber` (both null for a first post; the number builds the `#reply-<n>` link), `authorId` (the post's author, also on a Moderator's edit), `mentionedUserIds` (members newly recorded in `forum.mentions`, at most 10, never the author, without members who set the thread, or without a thread row its category, to Muted). Held back for a pending-approval post until its approval (FRM-14) |
| `forum.report.created` (v1) | forum (FRM-12, one per report, in the transaction that files it) | notification (`notification.moderation-queue`, FRM-12: `MODERATION_QUEUE` to every Moderator and Administrator from `MemberDirectory.staffWith`, title "New report about <thread title, "a reply in <title>" or @handle>" or, when this report hid the target, "Hidden by reports, waiting for review: …", link `/admin/moderation?target=<type>:<id>`; a recipient who still has an unread row with that link gets nothing more unless the report hid the target; the title comes from `forum.facade.ReportTargets` and `MemberDirectory`) | Payload: `reportId`, `targetType`, `targetId`, `hidden` (true when this report hid the target); no report text |
| `forum.report.decided` (v1) | forum (FRM-12, in the decision's transaction) | notification (`notification.report-outcome`, FRM-12: `REPORT_OUTCOME` to each of `reporterIds`, "Your report about <what> was reviewed: no action / content hidden / content removed / action taken against the author", linking to the thread while it is visible, to `/members/<handle>` for a member, else `/forum`; with `banRequested` a `MODERATION_QUEUE` row "Ban requested for @handle" to the Administrators, linking to `/admin/users/<id>`; the author comes from `forum.facade.ReportTargets`) | One decision closes every open report of a target. Payload: `targetType`, `targetId`, `decision` (`DISMISSED`/`HIDDEN`/`DELETED`/`AUTHOR_MUTED`), `banRequested`, `reporterIds` (each reporter once), `decidedBy`; no report text |
| `forum.answer.accepted` (v1) | forum (FRM-07) | notification (`notification.answer-accepted`, FRM-07: `ANSWER_ACCEPTED`) | Published in the transaction that changes the accepted answer to a new reply; none for the same reply again, none on a clear, none when the member who accepts wrote the reply (so the thread's author accepting their own reply publishes nothing). Payload: `threadId`, `replyId`, `replyNumber` (for the `#reply-<n>` link), `replyAuthorId`, `acceptedBy`. The subscriber builds the title and the link `/forum/t/<n>/<slug>#reply-<k>` from `ThreadDirectory.byId` (nobody is told when the thread is no longer visible). A Moderator's accept or clear on another member's (or a system) thread also writes the audit action `thread.answer-changed` as `forum.audit.recorded` (actor = the Moderator, target `thread`/id, `before`/`after` `{replyNumber}`, null for none) |
| `journal.rule.breached` (v1) | journal (JRN-13, in the transaction that gives a trade its entry; only when the entry is less than 24 hours old) | notification (`notification.rule-alert`, JRN-13: `RULE_ALERT` "Rule alert: a trade within <limit> minutes after a loss" or "… more than <limit> trades today", link `/journal/trades/<tradeId>`) | In-app alert of a rule breach. Payload: `alertId`, `userId`, `tradeId`, `rule` (`AFTER_LOSS`/`MAX_PER_DAY`), `limit`; no money, instrument, price or text (Phase 3 plan, decision 27) |
| `journal.trade.shared` (v1) | journal (JRN-15, in the transaction that stores the Shared trade) | forum (`forum.shared-trade`, JRN-15: one Thread in "Trade reviews" with the owner as author and the stored HTML as its first post, read from `journal.facade.SharedTradeView`; `shared_trade_threads` keeps it to one) | Post the anonymised trade ([ADR 0032](adr/0032-a-shared-trade-is-rendered-by-the-journal-and-posted-as-is.md)). Payload: `shareId`, `userId`. Audit `trade.shared` as `journal.audit.recorded` in the same transaction (actor the owner, target `shared-trade`/id, no journal content) |
| `journal.trade.unshared` (v1) | journal (JRN-15, on unshare, before a Trade deletion (JRN-03's undo included) and before the account deletion) | forum (`forum.shared-trade`, JRN-15: hides the Thread through FRM-08's hide, actor `system`, reason "Unshared by the author"; no Thread or an already hidden one: nothing) | Payload: `shareId`, `userId`. Audit `trade.unshared` in the same transaction (actor the owner, or `system` in the account deletion; `after {threadNumber}` while the Thread is visible); the public image copies are deleted after the commit |
| `journal.weekly-review.due` (v1) | journal (JRN-11, job `journal.weekly-review`, one per Weekly review the job creates, in the creation's transaction; none for a review created by hand) | notification (`notification.weekly-review-due`, JRN-11: `WEEKLY_REVIEW_DUE` "Your weekly review for <isoWeek> is ready", link `/journal/reviews/<isoWeek>`) | Reminder; the subscriber checks the week's format before it builds the title and link, and a second delivery writes nothing (inbox, `notifications_source_uq`). Payload: `reviewId`, `userId`, `isoWeek` (decision 27: no figures or text). The verb `due` is the one exception besides `identity.export.ready` to the past-tense rule, as the plan names it |
| `notification.newsletter.confirmation-requested` (sensitive, v1) | notification (NTF-06) | notification (`notification.newsletter-confirmation-email`: `sendNow` of `NEWSLETTER_CONFIRM`) | The double opt-in email; the module's own subscriber sends it so the link is never stored (Phase 2 plan, decision 29). Payload: `subscriberId`, `email`, `link` (`APP_PUBLIC_URL/subscribe/confirm#token=<raw>`), `expiresAt` (7 days) |

## 7. Security and the auth flow

### 7.1 Tokens and sessions

- **Access token:** JWT RS256, 15 minutes, signed by identity with a key from `JWT_SIGNING_KEYS_DIR` (one PKCS#8 PEM file
  per `kid`); claims `sub`, `sid` (session), `roles`, `perms`, `mfa` (true when the second factor was passed), `iss`, `aud`,
  `jti`. Kept in memory by the SPA only. JWKS at `/.well-known/jwks.json` for outside clients; the app validates tokens
  in-process ([ADR 0005](adr/0005-tokens-issued-in-house-with-rs256.md)).
- **Refresh token:** 256 random bits in an `HttpOnly; Secure; SameSite=Lax` cookie, path `/api/v1/auth`, 30 days sliding.
  Stored as a SHA-256 hash in `identity.refresh_tokens`; a session is a token family. Rotation is single use under a row
  lock; a reuse within 10 seconds of the rotation is a race (`401`, nothing revoked), later the whole family is revoked
  (`401 TOKEN_REUSED`) ([ADR 0006](adr/0006-sessions-and-rate-limits-in-postgresql.md)).
- **MFA ticket** (5 minutes, single use, an `MFA_TICKET` one-time token): what a password login with TOTP on returns instead of a
  session; `POST /api/v1/auth/login/totp` exchanges it with a code or a recovery code (5 attempts per ticket, 10 per account in
  15 minutes, [ADR 0008](adr/0008-totp-two-factor-for-staff-without-a-library.md)).
- **Single-use tokens** (email verification 24 h, email change 24 h, password reset 30 min, invitation 7 days, data export download 24 h,
  newsletter confirmation 7 days): 256 random bits, SHA-256 hash stored with an expiry.
- **Reusable link tokens** (Phase 2), stored the same way: a draft preview link (7 days, shows one revision, CMS-15) and an
  unsubscribe token (no expiry, can only turn emails off, carried in the URL path of `List-Unsubscribe`, a fresh one
  issued by the email sender for every email it sends, [ADR 0030](adr/0030-one-click-unsubscribe-tokens-in-the-url-path.md)).
- **Passwords:** BCrypt; at least 10 characters, checked against a list of 10 000 common passwords shipped as a resource.

### 7.2 Flows

```mermaid
sequenceDiagram
  participant B as Browser (SPA)
  participant A as app (identity)
  participant P as Google / GitHub
  B->>A: POST /api/v1/auth/login {email, password}
  alt staff account with TOTP
    A-->>B: 200 {mfaRequired, mfaTicket (5 min)}
    B->>A: POST /api/v1/auth/login/totp {mfaTicket, code}
  end
  A-->>B: 200 {accessToken} + Set-Cookie refresh (HttpOnly)
  B->>A: API calls with Authorization: Bearer
  B->>A: POST /api/v1/auth/refresh (cookie) when 401 or near expiry
  A-->>B: new access token + rotated cookie
  Note over B,P: OAuth login
  B->>A: GET /api/v1/auth/oauth/{google|github}/start
  A-->>B: 302 to the provider (state, PKCE)
  B->>P: consent
  P-->>A: GET /api/v1/auth/oauth/{provider}/callback?code
  A-->>B: 302 /auth/complete + Set-Cookie refresh (or a one-time mfaTicket for staff)
  B->>A: POST /api/v1/auth/refresh → access token
```

- **OAuth** ([ADR 0007](adr/0007-oauth-login-through-spring-security-with-a-local-fake-provider.md)): an OAuth identity
  is linked to an existing account only when the provider says the email is verified and it equals the account's email;
  otherwise a new account is created. Without client ids the provider buttons are hidden; locally a fake provider
  (`OAUTH_FAKE_ENABLED=true`, never in production) completes the flow without leaving the machine.
- **Two-factor** ([ADR 0008](adr/0008-totp-two-factor-for-staff-without-a-library.md)): TOTP (RFC 6238, SHA-1, 6 digits,
  30 s, ±1 step), the secret encrypted with `TOTP_ENCRYPTION_KEY`, 10 single-use recovery codes. Required for every staff
  role: a staff account without TOTP gets a token with `mfa: false` that only reaches `/api/v1/me/**` and the TOTP setup.
- **Anonymous endpoints** that touch accounts answer the same for every refusal and spend one BCrypt check even when there is
  nothing to check, so neither the answer nor the time tells whether an account exists.
- **Limits**: attempt counters in `identity.attempt_counters`, counted before the check in one statement (login 5 per
  15 min per account and per IP, register 5 per hour per IP, reset and resend 3 per hour per account); general request
  limits per IP and per account in memory (20 requests/s, burst 40) in `common` ([ADR 0006]); `429` with `Retry-After`.
- **Client IP** from `CF-Connecting-IP` as forwarded by Caddy, trusted only because 443 accepts Cloudflare addresses only;
  otherwise the socket address.

### 7.3 Rules for every endpoint

- Authenticated unless under `/api/v1/public/**` or `/api/v1/auth/**`, plus `/livez`, `/readyz`, `/.well-known/jwks.json`.
  Actuator runs on a separate management port that Caddy does not expose; API docs only locally.
- Data-level checks on every application method (own journal rows only, `user_id = sub`; own notifications; a reply edit by
  its author within the edit window or by a Moderator). Another person's row answers `404`.
- `404` or `403` (Phase 2 plan decision 51): acting on another Member's own row (their post, draft, notification,
  subscription, history) answers `404`, as if it did not exist; a caller who lacks the permission an action needs (a
  staff action, accepting an answer in someone else's thread without `FORUM_MODERATE`, a lock, a moderation decision)
  answers `403`, because the target itself is public.
- Email templates (stored in the database and editable by Administrators) are rendered only after `TemplateCheck`
  accepts them: `th:text`, `th:href` and `[[${name}]]` over declared variables (NTF-03). Two narrow extensions in Phase 2:
  `th:each="item : ${items}"` over a variable the template declares as a list, reading `${item.title}` and `${item.link}`
  only (NTF-05, digests), and `th:utext="${bodyHtml}"` for the variable `bodyHtml` only, whose value the application
  sanitized (NTF-07, newsletter issues). Nothing else unescaped; NTF-08's editor runs the same check.
- Sensitive actions write an audit entry: role changes, bans, mutes, publishing, unpublishing, redirect changes, moderation
  decisions, site settings, data exports, account deletion, newsletter sends, and in the private journal only the
  actions with a public effect: sharing and unsharing a trade (`trade.shared`, `trade.unshared`, Phase 3 decision 30).
- Security headers from Caddy: HSTS, `X-Content-Type-Options`, `Referrer-Policy`, a Content-Security-Policy that allows
  frames from `youtube-nocookie.com` only and images from self and `i.ytimg.com` (video thumbnails).

## 8. Frontend

React SPA served as static files by Caddy for every page; no server-side rendering and no SEO work beyond: `robots.txt`,
`sitemap.xml` from the database, a per-page `<title>`, and Open Graph tags injected by the server into `index.html` for post
and forum-thread URLs ([ADR 0013](adr/0013-spa-without-ssr-with-open-graph-injection.md)) and, from Phase 4, for every
public page of the old site's sitemap, each with a canonical link
([ADR 0034](adr/0034-head-tags-for-every-public-page-of-the-old-sitemap.md)).

```text
frontend/src/
├── app/            # router, providers, layouts (Public, Account, Journal, Admin), route guards
├── features/       # one folder per feature: api.ts (TanStack Query hooks + key factory), types.ts, schemas.ts (zod),
│                   # components/, pages/  — blog, series, forum, auth, account, journal, admin, notifications, newsletter
├── shared/
│   ├── api/        # axios client: bearer token, one refresh on 401, ProblemDetail → error code
│   ├── auth/       # Zustand store: access token in memory, user, permissions; <Can perm>
│   ├── types/api.ts   # generated by scripts/gen-api.sh, never edited
│   ├── components/ # PageSpinner, SvgChart, …
│   ├── richtext/   # RichTextView, YouTubeLite, CodeBlock (copy button), LazyRichTextEditor; editor/ RichTextEditor (TipTap)
│   └── hooks/      # usePageTitle, …
└── main.tsx
```

- **Bundle splitting:** every route group is a `React.lazy` import: `public` (blog, series, forum reading), `auth`,
  `account`, `forum-write` (composer, TipTap), `journal`, `admin` (CMS editor, moderation, settings). A guest reading a
  post downloads the shell and the `public` chunk only. `scripts/check-bundles.mjs` (run by `pnpm build`) reads the Vite
  manifest and fails when the entry or the `public` chunk imports anything from `features/admin`, `features/journal`,
  `shared/richtext/editor`, a TipTap or a ProseMirror package. The editor (TipTap, ProseMirror, `RichTextEditor`) is the
  `editor` chunk, reached only through `LazyRichTextEditor`'s dynamic import; the public rich-text pieces are the
  `richtext` chunk.
- **Types:** `sh scripts/gen-api.sh` runs `OpenApiDocumentIT`, which writes `frontend/openapi/platform.json` without a
  running stack; `pnpm gen:api` turns it into `src/shared/types/api.ts`. A feature's `types.ts` aliases the generated
  schemas.
- **YouTube:** `YouTubeLite` shows the thumbnail (`i.ytimg.com`) and a play button; the `youtube-nocookie.com` iframe is
  created only on click. Stored post HTML holds a placeholder element `<div data-youtube-id="…">`, never an iframe.
- **Code blocks:** monospace with a copy button; no syntax colours until a highlighting library is approved
  ([WAITING_ON_USER](WAITING_ON_USER.md)).
- **Charts** (journal analytics): small SVG components in `shared/components/SvgChart`, no chart library.
- **Language:** English only, no i18n library; API error codes map to English messages in one file.

## 9. Files and images

[ADR 0010](adr/0010-local-disk-file-storage-and-re-encoded-images.md). `common.storage.FileStorage` (put, open, delete,
exists, size) with one adapter, `LocalDiskFileStorage`, over the `uploads` volume:

- `public/` (post images, avatars, images of shared trades): served by Caddy at `/media/<key>` with a long cache;
- `private/` (journal screenshots, data exports): served only by the app after the owner check, `Cache-Control: private`.

Every uploaded image is decoded with the JDK's ImageIO (PNG and JPEG only, at most 10 MB and 40 megapixels, the size read
from the header before decoding), then **re-encoded**, which drops EXIF and every other metadata block. A per-user quota
(journal: 500 MB, settable in site settings) is checked before the write. Keys are random (`<prefix>/<yyyy>/<uuid>.<ext>`)
and checked for their module's prefix on every read. The post import (MIG-01, ADR 0033) stores the Old site's images
through the same `ImageProcessor` as Post images, once per post by `sha256`, without the per-uploader quota.

## 10. Deployment

[ADR 0016](adr/0016-one-vps-with-docker-compose-behind-cloudflare.md),
[ADR 0017](adr/0017-ci-cd-with-github-actions-ghcr-and-ssh.md),
[ADR 0018](adr/0018-nightly-backups-to-cloudflare-r2.md); the step-by-step runbook is [`DEPLOYMENT.md`](DEPLOYMENT.md).

| Piece | Choice |
|---|---|
| Server | One VPS, 2 vCPU / 4 GB / 40 GB (Hetzner CX22 class), Ubuntu LTS, Docker Compose |
| Containers | `caddy` (ports 443 and 80), `app` (memory limit 1.5 GB, JVM `-XX:MaxRAMPercentage=70`), `postgres` 16 (memory limit 1 GB), `backup` (runs on a schedule) |
| Edge | Cloudflare DNS zone `edgefromzero.com`, proxied records, SSL mode **Full (strict)** with a Cloudflare **Origin CA** certificate in Caddy; the firewall opens 443 to Cloudflare's IP ranges only, 22 to key-based SSH only |
| Environments | One: `beta.edgefromzero.com` from Phase 1 (`noindex` while `SITE_BETA=true`). At the Cut-over (MIG-06, DEPLOYMENT.md §10) the same stack becomes the apex `edgefromzero.com` (`DOMAIN`, `SITE_BETA=false`) and `www` and `beta` become Redirect hosts (`REDIRECT_HOSTS`: a second Caddy site block answering `301` to the apex, same path and query); the static site stays on Pages, one DNS change away, for 30 days (ADR 0021) |
| CI/CD | GitHub Actions: `ci.yml` on every push and pull request (its job `e2e`, on pushes of `main` and `feat/phase-*/build` only, builds the image and runs the Playwright launch tests and the launch check against the Launch stack, MIG-05); `deploy.yml` on a push to `main` after CI: build the image, push to GHCR (`ghcr.io/nguyenphamkhoi/edgefromzero-platform`), then SSH to the VPS as `deploy`, whose key may run only `deploy.sh <tag>` |
| Frontend delivery | The same image carries the SPA build; `deploy.sh` copies `dist/` into Caddy's volume, so the app's `index.html` template for Open Graph and the served files come from one build |
| Backups | Nightly `pg_dump -Fc` and the `uploads` volume, encrypted with `openssl` (AES-256, PBKDF2), uploaded to Cloudflare R2 with `curl --aws-sigv4`; 14 daily and 6 monthly kept; a monthly restore test into a scratch database |
| Email | Resend SMTP (free tier: 3 000 emails/month, 100/day); Mailpit locally |

## 11. Scheduled jobs

All with `@SchedulerLock(name = "<module>.<job>")`, idempotent and batched; a cron comes from a setting that tests disable.

| Job | Module | When | Does |
|---|---|---|---|
| `<module>.outbox-relay` | each | every 1 s | In-process event delivery (§6.2) |
| `<module>.event-cleanup` | each | daily 03:30 UTC | Deletes `PUBLISHED` outbox rows older than 7 days and inbox rows older than 30 days (dead letters stay) |
| `identity.token-cleanup` | identity | hourly (`platform.identity.token-cleanup-cron`) | Deletes refresh tokens expired over a day ago, single-use tokens past `expires_at` + 1 day, attempt counters started over a day ago, sessions revoked over a day ago or unused for 30 days; batches of 1000 (IDN-04); also (IDN-12) marks `READY` data exports past `expires_at` as `EXPIRED` and deletes the ZIP of every `EXPIRED` export |
| `identity.trust-levels` (IDN-15) | identity | nightly 02:30 UTC (`platform.identity.trust-levels-cron`) | Recomputes trust levels 0–2 from `forum.facade.ForumActivity` and the thresholds of `admin.facade.SiteSettings` (read once per run): `ACTIVE` accounts below level 3 and not locked, in pages of 500 by id (keyset), one batched facade call and one transaction per page; a conditional `UPDATE` (still a candidate at the level read) lets a concurrent override win; per changed account `identity.user.changed` (`["trustLevel"]`) and the audit entry `user.trust-level-changed` (actor `system`) in the same transaction; logs counts only |
| `identity.exports` | identity | every minute (`platform.identity.exports-cron`) | Builds requested data exports (IDN-12): the oldest `REQUESTED` row (no row lock: ShedLock keeps runs apart, the conditional `markReady` lets one win), at most five per run; one ZIP per request from every module's `PersonalDataExporter`, stored under `private/identity/exports/`; a failure marks the row `FAILED` |
| `identity.deletions` | identity | hourly (`platform.identity.deletions-cron`) | Executes deletions after the 7-day grace (IDN-13): accounts with `status = 'DELETION_SCHEDULED' AND deletion_due_at <= now`, at most 50 per run, each in its own transaction (`FOR UPDATE SKIP LOCKED`, status checked under the lock; an account under an active ban waits until the ban ends): anonymises the `users` row, deletes the account's other identity rows, writes `identity.user.deleted` and the audit entry; the avatar and export files are deleted after the commit |
| `identity.signing-key-retire` | identity | hourly | Retires a rotated key after the last token it signed expired |
| `content.publish-scheduled` (CMS-02) | content | every minute (`platform.content.publish-scheduled-cron`) | Publishes `SCHEDULED` posts whose `scheduled_at` passed (partial index `posts_scheduled_idx`), at most 100 per run, each in its own transaction with the effects of approve now (conditional update on the version, so a second run publishes nothing twice): `content.post.published` and the audit entry `post.published` with the actor `system` |
| `content.view-rollup` (CMS-13) | content | hourly at :05 UTC (`platform.content.view-rollup-cron`) | Folds raw view rows of earlier UTC days into daily totals in batches of 10 000, one statement each (delete returning with `SKIP LOCKED`, grouped insert, add on conflict), until a batch comes back short; then deletes the salts of earlier days; a second run changes nothing |
| `content.image-sweep` (CMS-07) | content | weekly, Sunday 04:30 UTC (`platform.content.image-sweep-cron`) | Deletes post images that no post, cover, revision or site page refers to and that are older than 7 days, so an image of a draft still being written survives (ADR 0010; Phase 2 plan decision 47): batches of 200 rows locked with `SKIP LOCKED`, each batch one transaction, the files removed after its commit; a second run deletes nothing more; not audited |
| `admin.audit-retention` | admin | daily 04:15 UTC | Deletes audit-log rows older than 2 years (`platform.admin.audit-retention`, `P730D`), in batches of 1000 |
| `notification.email-sender` | notification | every 10 s | Sends due email deliveries (outside any transaction), retries 1/5/30 min, then `FAILED`; for a delivery with an unsubscribe scope, a short transaction first stores a fresh unsubscribe token's hash, and the raw token goes only into that email's `List-Unsubscribe` header and body link (NTF-04, ADR 0030) |
| `notification.delivery-cleanup` | notification | daily 03:45 UTC | Deletes `SENT` email deliveries older than 90 days |
| `notification.notification-cleanup` (NTF-01) | notification | daily 03:50 UTC (`platform.notification.notification-cleanup-cron`) | Deletes notifications older than 180 days, in batches of 1000 |
| `notification.digests` (NTF-05) | notification | daily 07:00 UTC, weekly Monday 07:00 UTC | Builds digest emails, once per member and period (`digest_runs`), only when there is something new |
| `notification.newsletter-sender` (NTF-07) | notification | every minute | Queues the next batch of a sending issue within the daily mail cap |
| `journal.weekly-review` (JRN-11) | journal | hourly at minute 7 (`platform.journal.weekly-review-cron`, `0 7 * * * *` UTC) | Creates the previous ISO week's Weekly review for each member whose local time (profile time zone, `identity.facade.MemberTimeZones`) has passed Monday 06:00 and who has a closed trade entered that week, once per member and week (unique `user_id`, `iso_week`), and publishes `journal.weekly-review.due` for each in the creation's own transaction (Phase 3 plan, decision 25). Candidates are the members with a closed trade entered in the last 15 days, paged by id in batches of 200; `@SchedulerLock(name = "journal.weekly-review")`; a second run creates nothing more; not audited |

## 12. Monthly cost

| Item | USD / month |
|---|---|
| VPS 2 vCPU / 4 GB, IPv4 included (Hetzner CX22 class) | ≈ 5 |
| Cloudflare DNS, proxy, Origin CA, WAF basics (free plan) | 0 |
| Cloudflare R2 (free tier: 10 GB storage, 1 M writes, 10 M reads) | 0 |
| Resend (free tier: 3 000 emails/month, 100/day) | 0 |
| GitHub private repository, Actions (2 000 minutes/month), GHCR (500 MB, three image tags kept) | 0 |
| Domain `edgefromzero.com` (≈ 10 USD/year, already paid) | ≈ 0.85 |
| **Total** | **≈ 6** |

What would raise it: more than 100 emails a day (Resend Pro ≈ 20 USD, see WAITING_ON_USER), more than 10 GB of backups
(R2 ≈ 0.015 USD per GB), a vision AI reader for chart images (only if approved), a bigger VPS (CX32 ≈ 8 USD).

## 13. Non-functional targets and observability

- A post page: first contentful paint under 1.5 s on a cached Cloudflare edge; the guest JavaScript under 250 kB gzipped.
- API p95 under 300 ms at 20 requests/s on the VPS; the app at rest under 700 MB resident memory.
- Logs: JSON on stdout (`docker compose logs`), no personal data, request id on every line. Actuator health, info and
  Prometheus metrics on the management port only. An outside uptime check is listed in WAITING_ON_USER (later).
- Backups: recovery point 24 h, recovery time 2 h, proven by the monthly restore test.
