# EdgeFromZero platform — Feature backlog

> Build in phase order, one command per phase: `/build-phase <n>` ([features/README.md](features/README.md) §7). Each
> feature has an ID used in commit messages (`feat(forum): FRM-07 accepted answer`). A phase builds its **MVP** rows; the
> **Later** rows (end of this file) are built one at a time with `/feature <ID>` when the owner asks. Architecture:
> [ARCHITECTURE.md](ARCHITECTURE.md). Rules: [CODING_RULES.md](CODING_RULES.md). What waits on the owner:
> [WAITING_ON_USER.md](WAITING_ON_USER.md).
>
> Definition of Done for every feature:
> - [ ] Flyway migration in the module's folder (if the schema changes) and `docs/DATABASE.md` updated
> - [ ] Domain logic with unit tests; application service with permission and data-level checks
> - [ ] Endpoint with OpenAPI annotations and integration tests (Testcontainers): success, validation error, forbidden,
>       not found, business-rule conflict
> - [ ] Events through the outbox, subscribers idempotent, ARCHITECTURE §6.4 updated (if any)
> - [ ] Frontend route or component (if listed) with component tests; generated API types
> - [ ] Module boundaries respected (the ArchUnit and SQL boundary tests pass)
> - [ ] Acceptance criteria below all pass
>
> IDs: `IDN` identity · `CMS` blog content · `FRM` forum · `JRN` trading journal · `NTF` notifications and newsletter ·
> `ADM` administration · `OPS` platform and operations · `MIG` migration and launch.

## Phase overview

| Phase | Goal | Features | Estimate | Demoable result | Status |
|---|---|---|---|---|---|
| 1 — Foundation, identity, admin core, deploy | The skeleton runs on beta with real accounts | OPS-01 – OPS-11, IDN-01 – IDN-14, IDN-16, IDN-17, NTF-02, NTF-03, ADM-01, ADM-02 | 31 features; about 3 runs of `/build-phase 1` (25–35 agent hours) + 2–3 hours of the owner's (VPS, Cloudflare, secrets) | `https://beta.edgefromzero.com`: register, verify by email, log in with a password, Google or GitHub, TOTP for the admin, manage users, read the audit log; a merge into `main` deploys by itself; last night's backup is in R2 | Done |
| 2 — Community | Blog CMS, forum, notifications, the rest of admin | CMS-01 – CMS-15, CMS-18, FRM-01 – FRM-15, NTF-01, NTF-04 – NTF-08, IDN-15, ADM-03 – ADM-07, OPS-12 | 44 features; about 4 runs (35–45 agent hours) | Write, review, schedule and publish a post with a YouTube video and code; it appears in RSS, the sitemap and search, with a Discussion thread; members reply, quote, mention, react, accept answers, report; moderators work the queue; shared links show a preview card | Done |
| 3 — Trading journal | The private journal, from trade entry to weekly review | JRN-01 – JRN-15 | 15 features; about 2–3 runs (20–30 agent hours) | Import an MT5 demo report, add the plan, screenshots (pasted) and review of a trade, see expectancy by setup and the cost of each mistake, get a rule alert, write the weekly review, share one trade anonymised to the forum | In progress |
| 4 — Migration and launch | Every old URL works on the platform; the domain moves | MIG-01 – MIG-06 | 6 features; 1–2 runs (10–15 agent hours) + 1 hour of the owner's (cut-over) | The URL comparison report is all green; subscribers imported; `edgefromzero.com` served by the VPS, the static site one DNS change away | In progress |

Estimates assume the waiting items for that phase are done or faked; a phase never stops for them.

---

## Phase 1 — Foundation, identity, admin core, deploy

Plan and specs: [docs/features/phase-1/](features/phase-1/README.md)

### Platform and operations

| ID | Feature | Acceptance criteria |
|---|---|---|
| OPS-01 | Monolith skeleton | `backend/` builds with `./mvnw clean verify`; packages `common`, `app` and the six modules exist; one Flyway history per schema (`identity`, `content`, `forum`, `journal`, `notification`, `admin`), `search_path = public`; `ModuleBoundaryTest`, `ArchitectureTest` per module and `ModuleSqlBoundaryTest` pass and fail on a planted violation; `./mvnw clean verify -Dmodule=<m>` runs only that module's tests plus the boundary tests; `/livez`, `/readyz`; errors as `ProblemDetail` with `code`; JSON logs with a request id; JaCoCo report, domain + application coverage ≥ 80 % |
| OPS-02 | Events: outbox, in-process relay, inbox, dead letters | ADR 0004 as written; a subscriber's failure leaves the producer's commit intact; a duplicate delivery changes nothing; 3 failed rounds give a dead letter; `REDRIVE` re-delivers; a sensitive event's row is deleted after delivery; `InProcessEvents.deliverTo` test helper; `*.audit.recorded` contract defined |
| OPS-03 | React shell | Vite + React 18 + Ant Design app with layouts Public, Account, Admin (Journal added in Phase 3); routes are lazy chunks; axios client with bearer token and one refresh on 401; Zustand auth store with the access token in memory only; `<Can perm>`; `usePageTitle` on every route; 404 page; `sh scripts/gen-api.sh` generates `src/shared/types/api.ts`; `scripts/check-bundles.mjs` fails the build when the public chunk reaches admin code; Vitest and one Playwright smoke test |
| OPS-04 | Local development | `deploy/compose.yml` runs PostgreSQL 16 and Mailpit (ports chosen not to clash with EduMng); profile `app` adds the app image and Caddy; a development signing key is generated on first start into an ignored folder; the first Administrator comes from `BOOTSTRAP_ADMIN_EMAIL` (invitation email to set the password); `docs/LOCAL_DEVELOPMENT.md` lists every command, port and variable |
| OPS-05 | Request rate limits and client IP | In-memory token buckets per IP and per account (20/s, burst 40) with `429` + `Retry-After`; the client IP from `CF-Connecting-IP` only when `TRUSTED_PROXY_HEADER` is set; tests for the limit and the header spoofing case |
| OPS-06 | File storage and images | `FileStorage` port with the local-disk adapter (ADR 0010); PNG and JPEG only, ≤ 10 MB, ≤ 40 MP checked from the header before decoding; re-encoded without EXIF (a test image with GPS EXIF comes out without it); keys generated with the module prefix; path traversal refused; per-user quota; public files under `/media/` |
| OPS-07 | Docker image and production compose | One multi-stage image (frontend build → jar → JRE 21 runtime with `tesseract-ocr`, non-root user, health check on `/livez`); `deploy/prod/compose.prod.yml` with caddy, app, postgres, memory limits; `Caddyfile` with the Origin CA certificate, SPA fallback, `/api`, `/rss.xml`, `/sitemap.xml`, `/robots.txt`, `/.well-known/jwks.json` → app, `/media` from the volume, security headers, `noindex` while beta; started locally with `DOMAIN=localhost` and `docker stats` recorded |
| OPS-08 | VPS and Cloudflare runbook | `docs/DEPLOYMENT.md` steps 1–8 complete and checked against the files; `deploy/prod/cloudflare-ips.sh` (ufw rules for Cloudflare ranges), `deploy/prod/deploy.sh <tag>` (pull, copy SPA files, up, wait for `/readyz`, roll back on failure), `deploy/prod/.env.example` with every variable and no value; the owner's steps listed in WAITING_ON_USER |
| OPS-09 | CI | `.github/workflows/ci.yml` as ADR 0017: backend verify and Spotless, frontend checks and build with the bundle check, Playwright smoke; runs on push and pull request; green on `main` |
| OPS-10 | Deploy to beta | `.github/workflows/deploy.yml`: after CI on `main`, build and push the image to GHCR (three tags kept), SSH to the forced `deploy.sh`; skipped with a notice while `VPS_HOST` is unset; a failed `/readyz` rolls back |
| OPS-11 | Backups and restore test | `deploy/backup/` image and scripts (ADR 0018); nightly encrypted `pg_dump`, uploads and keys to R2 with retention 14 daily / 6 monthly; monthly restore test that compares row counts and mails the result; both tested locally against a fake S3 endpoint (a local `nginx` PUT target or `--dry-run`) and documented |

### Identity

| ID | Feature | Acceptance criteria |
|---|---|---|
| IDN-01 | Register | `POST /api/v1/auth/register` (email, password, display name, handle); email unique case-insensitive; handle 3–20 of `[a-z0-9_]`, unique, reserved words refused; password ≥ 10 characters and not in the common-password list; status `PENDING_VERIFICATION`, role MEMBER; honeypot; 5/hour/IP; the same answer whether or not the email exists (an existing address gets an "you already have an account" email instead) |
| IDN-02 | Email verification | Single-use link valid 24 h; status → `ACTIVE`; resend always `202`, at most 3/hour/account; an unverified account can log in but cannot post or open the journal |
| IDN-03 | Login | `POST /api/v1/auth/login` returns the access token and sets the refresh cookie; wrong credentials `401 INVALID_CREDENTIALS` for unknown email too, with a dummy BCrypt check; 5 failures / 15 min per account and per IP → `429`; banned account → the same `401` plus nothing revealed; staff with TOTP → `mfaRequired` + ticket |
| IDN-04 | Refresh rotation | ADR 0006: single use under a row lock; reuse within 10 s → `401 REFRESH_TOKEN_INVALID` without revocation; later reuse → family revoked, `401 TOKEN_REUSED`, audited; 20 parallel refreshes with one token → exactly one success (test) |
| IDN-05 | Logout | Ends the current session (family) and clears the cookie; "log out everywhere" ends every session |
| IDN-06 | Forgot and reset password | Always `202`; email only for an existing account, 3/hour/account; link 30 min, single use; reset revokes every session, clears the login limit and activates a pending account |
| IDN-07 | Change password and email | Password change needs the current one and revokes the other sessions; email change sends a link to the new address and a notice to the old one; the change applies only after the link |
| IDN-08 | OAuth login (Google, GitHub) | ADR 0007: start and callback endpoints; link by verified equal email, otherwise a new account; buttons only for configured providers; the local fake provider completes the flow in tests and in local development; unlink needs a password set; staff pass TOTP after OAuth |
| IDN-09 | Two-factor (TOTP) | ADR 0008: setup with Base32 secret and `otpauth://` link, confirmed by one code; 10 recovery codes shown once; RFC 6238 vectors pass; a step is used once; required for staff (`mfa: false` tokens reach only `/me` and setup); disable needs a code |
| IDN-10 | Roles and permissions | Roles ADMIN, MODERATOR, AUTHOR, MEMBER, combinable; role → permission map in code, tested; every staff endpoint checks a permission; role changes audited and published as `identity.user.changed`; the last Administrator cannot lose the role |
| IDN-11 | Profile | `GET/PATCH /api/v1/me`: display name, handle (changeable once per 30 days), bio (300 characters, plain text), website link, time zone (IANA), avatar (OPS-06, 256×256 crop); public profile `GET /api/v1/public/members/{handle}` shows name, avatar, bio, join date, trust level, roles |
| IDN-12 | Data export | `POST /api/v1/me/exports`: a job builds a ZIP of JSON files from every module's `PersonalDataExporter` (identity, content, forum, journal, notification) plus the account's uploads; email with a single-use link valid 24 h; one export per 24 h; the journal's part is complete (trades, images) |
| IDN-13 | Account deletion | Request with the password (or a fresh OAuth login); 7-day grace, cancellable by logging in; then `identity.user.deleted`: journal and uploads deleted, notifications and subscriptions deleted, forum posts kept under "deleted member" with the profile removed, posts by an Author reassigned to the site; the email is freed |
| IDN-14 | Sessions | `GET /api/v1/me/sessions` (device, IP, last used, current), `DELETE /api/v1/me/sessions/{id}` |
| IDN-16 | Ban and mute | Administrators ban (until a date or forever, with a reason): login refused, sessions revoked, `identity.user.banned`; Moderators mute (until a date): the forum refuses new posts (Phase 2 enforces); both audited and shown on the profile to staff only |
| IDN-17 | Signing keys and JWKS | ADR 0005: active and retiring keys published at `/.well-known/jwks.json`; rotation by configuration and restart; the retire job; a missing key file stops the start |

### Notifications (needed by identity)

| ID | Feature | Acceptance criteria |
|---|---|---|
| NTF-02 | Email delivery | ADR 0011: `EmailSender` port; `PENDING` → `SENT` / `FAILED` with retries 1, 5, 30 min; sensitive emails sent by the subscriber and never stored with their link; the shared daily cap; Mailpit locally; one adapter test against a Mailpit container |
| NTF-03 | Email templates | `notification.email_templates` seeded for the account emails (verify, reset, already registered, email change, export ready, deletion scheduled, invitation); rendered with the allowlist check; a seed that fails the check fails the build |

### Administration core

| ID | Feature | Acceptance criteria |
|---|---|---|
| ADM-01 | User management | `/admin/users`: search by email, handle, name, role, status; detail with roles, sessions, OAuth links, TOTP state, sanctions; actions: change roles, resend verification, ban/unban, mute, reset TOTP, revoke sessions; every action audited; requires ADMIN with `mfa` |
| ADM-02 | Audit log | `admin.audit_log` fed by `*.audit.recorded` (actor, action, target type and id, IP, before/after JSON without secrets, time); `GET /api/v1/admin/audit-log` filtered by actor, action, target, date; kept 2 years, then deleted by a job |

---

## Phase 2 — Community

Plan and specs: [docs/features/phase-2/](features/phase-2/README.md)

### Blog content (CMS)

| ID | Feature | Acceptance criteria |
|---|---|---|
| CMS-01 | Posts | Author creates and edits posts in the TipTap editor (ADR 0009): title ≤ 70, excerpt 50–160, kind `article`/`show-notes`/`gotcha` (gotcha requires `errorText`), topics ≥ 1, cover requires alt text, YouTube id, `repoRef` (git tag of the trading repo); the same rules as the old blog's frontmatter schema; sanitized on save |
| CMS-02 | Publishing workflow | States `DRAFT` → `IN_REVIEW` → `SCHEDULED` / `PUBLISHED` → `UNPUBLISHED`; an Author submits, an Administrator approves (publish now or at a time), sends back with a comment, or unpublishes; the scheduled job publishes within a minute; invalid transitions `409`; every transition audited; drafts and scheduled posts never appear in any public answer |
| CMS-03 | Revisions | A revision on every submit and every edit of a published post (who, when, title, excerpt, body); list and view revisions; restore a revision as a new draft change |
| CMS-04 | Series and lessons | Series (slug, title, description, status ongoing/completed), ordered lessons (posts), move and reorder; `/series/<slug>/` lists the lessons in order with the member's progress; a post shows "lesson n of m" with previous and next |
| CMS-05 | Topics and kinds | Topics (slug from the name, the old blog's `topicSlug` rule); `/topics/<slug>/`; `/gotchas/` lists gotcha posts titled with their error text; `/posts/` paginated |
| CMS-06 | Slugs and redirects | Slug from the title until the first publication, frozen after; an Administrator may change a published slug only by creating a redirect (old → new) in the same action; redirect table managed in admin (`/admin/redirects`); the OG/HTML route and the API answer 301 for an old slug; loops refused |
| CMS-07 | Post images | Upload or paste into the editor (OPS-06), alt text required before publishing; images under `public/content/` |
| CMS-08 | Discussion thread per post | `content.post.published` creates one thread in the system category "Blog discussions" (title = post title, first post = excerpt + link), once per post; the post page shows the thread's latest replies and a link; unpublishing locks it; a slug change updates the link |
| CMS-09 | Search | ADR 0015: `/search/?q=` over posts (and forum threads, tab), ranked, with highlighted snippets; drafts never match |
| CMS-10 | RSS | ADR 0014: `/rss.xml` with the 30 latest published posts; valid RSS 2.0 (test against the schema's required elements) |
| CMS-11 | Sitemap and robots | ADR 0014: `/sitemap.xml`, `/sitemap-index.xml` → 301, `/robots.txt`, beta disallow |
| CMS-12 | Public blog pages | `/`, `/posts/`, `/posts/<slug>/`, `/series/<slug>/`, `/topics/<slug>/`, `/gotchas/`, `/about/`, `/subscribe/`, `/search/` exactly as the old site's URLs (trailing slash canonical, the other form redirects); post page: reading time, table of contents from h2/h3, YouTube lite (iframe on click only), copy button on code blocks, callouts, `[t=m:ss]` timestamp links, repo tag link, series navigation, published and updated dates |
| CMS-13 | View counts | One view per visitor per post per day (hash of IP + user agent + day, never stored raw; known bots excluded); raw counts rolled up hourly; shown to staff on the post list and the dashboard |
| CMS-14 | Reading progress | A member's lesson is marked read when the end of the post is reached (or by hand); series page shows the progress; `GET /api/v1/me/reading-progress` |
| CMS-15 | Draft preview | A preview link with a single-use-per-revision token (7 days) shows a draft to anyone holding it, with `noindex` |
| CMS-18 | Site pages | Administrator-managed pages: About, Privacy policy, Terms, at fixed slugs (`/about/`, `/privacy/`, `/terms/`); same editor and sanitizer; linked in the footer |

### Forum

| ID | Feature | Acceptance criteria |
|---|---|---|
| FRM-01 | Categories | Admin CRUD (name, slug, description, order, colour, who may start threads: everyone / staff; Q&A mode on or off); system category "Blog discussions" cannot be deleted; `/forum` lists categories with counts and latest activity |
| FRM-02 | Tags | Moderators manage the tag list; up to 3 tags per thread; filter threads by tag |
| FRM-03 | Threads | Create (title 10–120, body), view at `/forum/t/<number>/<slug>` with paginated replies (20), list by category: latest, top (by reactions in a period), unanswered; edit by the author within 24 h, by Moderators always; view count; members only (verified, not muted) |
| FRM-04 | Replies and quotes | Reply to the thread or to a reply; quote a selection (quote block with author and link); edit window 24 h; delete own reply (soft, "deleted" placeholder); body sanitized (ADR 0009) |
| FRM-05 | @mentions | `@handle` autocomplete; a mention of an existing member becomes a profile link and publishes `forum.member.mentioned` (at most 10 per post; no self-mention notification) |
| FRM-06 | Reactions | Fixed set (👍 ❤️ 🎯 💡 😂), one of each per member per post, toggle; counts shown; reactions on own posts refused |
| FRM-07 | Accepted answer | In a Q&A category the thread author or a Moderator marks one reply as the accepted answer (changeable); shown under the first post; thread shows "solved"; `forum.answer.accepted` |
| FRM-08 | Pin, lock, move, hide | Moderators pin (per category and globally), lock (no new replies), move to another category, hide and restore a thread or reply; all audited |
| FRM-09 | Edit history | Every edit after 5 minutes keeps a revision; "edited" marker; history visible to the author and Moderators |
| FRM-10 | Subscriptions | Watch a thread or a category (watching / normal / muted); auto-watch threads one creates or replies to (setting); `forum.reply.created` notifies watchers except the author |
| FRM-11 | Forum search | ADR 0015: title and first post, filter by category, tag, solved; results link to the thread |
| FRM-12 | Reports and moderation queue | Report a thread, reply or member with a reason (spam, abuse, off-topic, other + text); one open report per member per target; 3 reports from trust level ≥ 2 hide the target pending review; queue for Moderators: dismiss, hide, delete, mute the author, ban request to Admins; the reporter is told the outcome |
| FRM-13 | Member activity | Public profile shows the member's threads, replies, reactions received, accepted answers; hidden content excluded |
| FRM-14 | Anti-spam | ADR 0012: rate limits by trust level, link and image limits, honeypot, captcha port (no-op), a trust-level-0 post with a link goes to the moderation queue before it is visible |
| FRM-15 | Read tracking | Per member and thread the last read reply number; unread counts on lists; "jump to first unread" |

### Notifications and newsletter

| ID | Feature | Acceptance criteria |
|---|---|---|
| NTF-01 | In-app notifications | Bell with unread count (polled every 60 s), list, mark one or all read; types: reply to watched thread, mention, accepted answer, report outcome, moderation queue (staff), rule alert (Phase 3), weekly review due (Phase 3); own rows only (`404` otherwise) |
| NTF-04 | Preferences | Per type: in-app, email, digest, off; one-click unsubscribe link per type in every email (no login needed) |
| NTF-05 | Digests | Daily and weekly summary emails of watched threads and new posts, only when there is something new; respects preferences and the mail cap |
| NTF-06 | Newsletter subscription | `/subscribe/` form (also under posts): double opt-in (confirmation link 7 days), honeypot, 3/hour/IP, the same answer for known addresses; members can subscribe from their settings in one click |
| NTF-07 | Newsletter issues | Administrator composes an issue (subject, body with the editor, or "from post"), previews, sends a test to self, sends to confirmed subscribers within the daily cap with progress shown; unsubscribe link and headers; issue archive in admin |
| NTF-08 | Template editor | Administrators edit email templates with the variable list, a preview with sample values and the allowlist check (`400 TEMPLATE_INVALID`) |

### Identity (needs the forum)

| ID | Feature | Acceptance criteria |
|---|---|---|
| IDN-15 | Trust levels | ADR 0012 levels 0–3 recomputed nightly from `forum.facade.ForumActivity`; level 3 and manual locks set by Administrators; level changes publish `identity.user.changed` and are shown on profiles |

### Administration

| ID | Feature | Acceptance criteria |
|---|---|---|
| ADM-03 | Dashboard | Members (total, new this week), posts (published, in review, scheduled), forum (threads and replies in 7 days, open reports), email (sent today against the cap, failed), dead letters per module, last backup and restore test result; staff only |
| ADM-04 | Moderation workspace | The FRM-12 queue, hidden content, muted members, with filters and bulk dismiss; Moderators and Administrators |
| ADM-05 | Site settings | Site name, tagline, description, social links, announcement banner, registration open or closed, beta flag display, trust-level thresholds, rate limits, quotas; validated, cached, audited |
| ADM-06 | Email and event health | Lists of failed email deliveries (retry, discard) and dead letters (re-drive, discard), with the error; Administrators |
| ADM-07 | Review queue | Posts `IN_REVIEW` with the diff to the last published revision, approve/schedule/send back (the CMS-02 actions in one place) |

### Platform

| ID | Feature | Acceptance criteria |
|---|---|---|
| OPS-12 | Open Graph injection | ADR 0013: `/posts/<slug>/` and `/forum/t/<n>/<slug>` HTML requests return `index.html` with escaped title, description, image, URL, type; unknown or draft → 404 with the plain shell; redirect-table slug → 301; tested with a crawler user agent and a script-injection title |

---

## Phase 3 — Trading journal

Plan and specs: [docs/features/phase-3/](features/phase-3/README.md)

Every journal endpoint is the owner's only (`user_id = sub`, another account's row answers `404`); no admin access
(ADR 0024).

| ID | Feature | Acceptance criteria |
|---|---|---|
| JRN-01 | Accounts and instruments | Trading accounts (name, broker, platform, demo or live, currency, server UTC offset, starting balance, archived); instruments per user from a seed list (XAUUSD, EURUSD, GBPUSD, USDJPY, US30, NAS100, BTCUSD) with contract size, tick size, tick value, digits; editable |
| JRN-02 | Trades by hand | Create a trade as planned, open or closed: account, instrument, direction, entry time and price, size, initial SL and TP, final SL and TP, one or more exits (partial), commission, swap; computed gross and net result, initial risk, R-multiple (null without an initial SL), duration; plan vs execution shown side by side (planned entry/SL/TP/size vs actual); state rules `PLANNED` → `OPEN` → `CLOSED`, `PLANNED` → `CANCELLED`; money in the account currency with `NUMERIC`, never floating point |
| JRN-03 | MT5 report import | ADR 0024: HTML report and CSV; dry run shows the rows first; duplicates by position id update only execution fields; server time converted with the account's offset; a report of another account's login number is refused unless confirmed; import batches listed and undoable (deletes the trades the batch created) |
| JRN-04 | Setups | The owner's playbook: name, description, timeframe(s), rules (an ordered checklist), active or retired; a trade has at most one setup |
| JRN-05 | Reason for the trade | Structured fields: setup, thesis (text), confluences (list from the setup and free items), higher-timeframe context, entry/SL/TP rationale, invalidation, confidence 1–5, emotion before (list + intensity 1–5), checklist answers; required before a planned trade becomes open when the setting "require plan" is on |
| JRN-06 | Screenshots | Upload, paste from the clipboard, or a TradingView snapshot link (`tradingview.com/x/…`, stored as a link, not fetched); stages before entry / at entry / at exit / review; EXIF stripped (OPS-06); per-user quota 500 MB with usage shown; served privately; delete |
| JRN-07 | Chart image reading | ADR 0019: "Read from image" on a screenshot fills only empty fields, each marked until confirmed; nothing is saved without the user's confirmation; with no reader available the button says so |
| JRN-08 | Review after the trade | Plan followed (yes / partly / no), mistakes (JRN-09), emotion after, what went well, lesson, link to a blog lesson (post picker over published posts), entry and exit images side by side; a closed trade without a review is listed as "to review" |
| JRN-09 | Mistake taxonomy | Default mistakes in four groups (plan, execution, risk, psychology: e.g. moved stop-loss, entered before confirmation, oversized, revenge trade, FOMO entry, early exit); custom mistakes; merge and retire; each mistake on a trade can carry its estimated cost in R |
| JRN-10 | Analytics | For a filter (accounts, dates, setup, instrument, tags): trade count, win rate, average win and loss in R, expectancy in R and money, profit factor, max drawdown (R and money) on the closed-trade curve, longest win and loss streaks; breakdowns by setup, by mistake (count, total R lost), by instrument, by weekday and hour (in the user's time zone); equity curve in R as an SVG chart; numbers match a fixture computed by hand |
| JRN-11 | Weekly review | A review per ISO week (created Monday with the week's figures): the figures, top mistakes, best and worst trade links, notes, focus for next week; reminder notification; list of past reviews |
| JRN-12 | Pre-trade checklist | Built from the setup's rules plus "avoid <mistake>" items for the 3 most frequent mistakes of the last 30 closed trades; answered when planning a trade; answers stored with the trade |
| JRN-13 | Rule alerts | Settings: N minutes after a losing trade (default 30), more than N trades a day (default 3); a trade opened inside a rule gets a flag and `journal.rule.breached` (in-app alert); alerts listed in analytics with their outcomes |
| JRN-14 | CSV export | Export the filtered trades with every field as CSV (plain values, no formulas, a cell starting with `=`, `+`, `-` or `@` prefixed with `'`) |
| JRN-15 | Share a trade anonymised | ADR 0024: choose fields and images, preview the exact post (no money amounts, sizes, prices, account names or numbers), post to the "Trade reviews" category as the owner; the shared copy does not change when the trade is edited; unshare hides the thread |

---

## Phase 4 — Migration and launch

Plan and specs: [docs/features/phase-4/](features/phase-4/README.md)

| ID | Feature | Acceptance criteria |
|---|---|---|
| MIG-01 | Import posts and series | ADR 0022: every post of `../edgefromzero.dev/content/posts` and the series of `content/series/*.yaml` imported with identical slugs, dates, kinds, topics, series positions, YouTube ids, `repoRef`, `errorText`, covers and images; code blocks keep their language and get the copy button; `> **Note:**` callouts become callouts; timestamp links kept; drafts stay drafts; re-running changes nothing; each published post gets its Discussion thread (ADR 0020) |
| MIG-02 | Redirects for old paths | Every URL of the old site that the platform does not serve under the same path gets a redirect (`/sitemap-index.xml`, trailing-slash variants, `/rss.xml` kept); Pagefind assets (`/pagefind/*`) answer 410 |
| MIG-03 | Old-vs-new URL comparison | `scripts/compare-urls.sh <old-base> <new-base>` reads the old sitemap and RSS, requests every URL on both, and reports per URL: status (200 or one 301 to the expected place), title, meta description, Open Graph title and image, canonical; exits non-zero on any difference; the report is attached to the phase close |
| MIG-04 | Newsletter import | ADR 0023: Kit CSV upload in admin, dry run with counts, import as `CONFIRMED` or `UNSUBSCRIBED`, duplicates merged, audited |
| MIG-05 | Launch hardening | Playwright end-to-end tests of the main flows against the production compose (register → verify → post → reply → report; publish; journal import); CSP and security headers checked; rate limits verified; `pnpm audit` and the image scan clean of high findings; a restore drill on a scratch VPS or locally from the R2 backup, timed; 404, 500 and maintenance pages; privacy policy published |
| MIG-06 | DNS cut-over | DEPLOYMENT.md §10 complete: checklist, the owner's DNS steps, the checks after the switch (compare-urls against the apex, RSS, OG previews), rollback in 5 minutes by re-attaching the domain to Pages, beta → 301; the static site untouched for 30 days (ADR 0021) |

---

## Later (not in a phase)

Built one at a time with `/feature <ID>` when the owner asks; several need an approval or an account
([WAITING_ON_USER.md](WAITING_ON_USER.md)).

| ID | Feature | Why later |
|---|---|---|
| CMS-16 | Related posts under a post | Nice to have; needs enough posts |
| CMS-17 | Syntax highlighting of code blocks | Needs a library (approval) |
| CMS-19 | Post scheduling calendar view | Convenience |
| FRM-16 | Composer drafts saved automatically | Convenience |
| FRM-17 | Polls | Not needed at launch |
| FRM-18 | Private messages | Moderation cost; not needed at launch |
| FRM-19 | Badges | Not needed at launch |
| JRN-16 | Calendar heatmap of results by day | Convenience |
| JRN-17 | Import the `edgefromzero-trading` journal (`logs/journal.jsonl`) | That journal's format is still being built (trading repo Phase 4) |
| JRN-18 | Vision AI chart reader adapter | Costs money per image (approval) |
| JRN-19 | Import a TradingView snapshot image from its link | Fetches a third-party site |
| IDN-18 | QR code for TOTP setup | Needs a library (approval) |
| IDN-19 | Passkeys (WebAuthn) | Needs a library |
| NTF-09 | Web push notifications | Needs a push service and keys |
| OPS-13 | Outside uptime monitoring and alerting | Needs an account (UptimeRobot or Cloudflare health checks) |
| OPS-14 | Maintenance mode toggle | Convenience; a static page in Caddy covers deploys |
| OPS-15 | Turnstile captcha adapter | Needs approval of the service and its keys |
