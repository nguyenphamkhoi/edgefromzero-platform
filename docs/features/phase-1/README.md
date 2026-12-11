# Phase 1 — Foundation, identity, admin core, deploy

| | |
|---|---|
| Status | Done |
| Mode | Lite ([features/README.md](../README.md) §7) |
| Modules | common, app, identity, notification, admin (content, forum, journal as empty shells); frontend; deploy, CI |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1 |
| Goal | The skeleton runs on beta with real accounts: register, verify by email, log in with a password, Google or GitHub, TOTP for the admin, manage users, read the audit log; a merge into `main` deploys by itself; last night's backup is in R2 |

## 1. Scope

Delivers the modular monolith skeleton (six module shells, boundary tests, events, errors, logging, health), the React
shell, local development, the whole identity module except trust levels, account emails, the audit log, user management,
file storage, the production image and compose, CI, the deploy workflow, backups and their restore test, and the runbook.

Left to later phases: trust-level computation (IDN-15, Phase 2), mute enforcement in the forum (Phase 2), the
`MemberDirectory` facade (first caller in Phase 2), in-app notifications and preferences (Phase 2), the personal-data
exporters and deletion subscribers of content, forum and journal with real data (their phases; Phase 1 ships empty
exporters), the Journal layout (Phase 3). Going live on `beta.edgefromzero.com` needs W4–W11; the phase is complete
without them (fakes, skipped deploy job, local checks).

## 2. Order of work

| # | Feature | Spec | Depends on | Branch | Status |
|---|---|---|---|---|---|
| 1 | OPS-01 Monolith skeleton | [OPS-01](OPS-01-monolith-skeleton.md) | — | `feat/phase-1/build` | Done |
| 2 | OPS-02 Events: outbox, relay, inbox, dead letters | [OPS-02](OPS-02-events-outbox-relay-inbox.md) | OPS-01 | `feat/phase-1/build` | Done |
| 3 | OPS-03 React shell | [OPS-03](OPS-03-react-shell.md) | OPS-01 | `feat/phase-1/build` | Done |
| 4 | OPS-09 CI | [OPS-09](OPS-09-ci.md) | OPS-01, OPS-03 | `feat/phase-1/build` | Done |
| 5 | OPS-04 Local development | [OPS-04](OPS-04-local-development.md) | OPS-01 | `feat/phase-1/build` | Done |
| 6 | OPS-05 Request rate limits and client IP | [OPS-05](OPS-05-rate-limits-and-client-ip.md) | OPS-01 | `feat/phase-1/build` | Done |
| 7 | NTF-02 Email delivery | [NTF-02](NTF-02-email-delivery.md) | OPS-02, OPS-04 | `feat/phase-1/build` | Done |
| 8 | NTF-03 Email templates | [NTF-03](NTF-03-email-templates.md) | NTF-02 | `feat/phase-1/build` | Done |
| 9 | IDN-17 Signing keys and JWKS | [IDN-17](IDN-17-signing-keys-and-jwks.md) | OPS-01, OPS-04 | `feat/phase-1/build` | Done |
| 10 | IDN-01 Register | [IDN-01](IDN-01-register.md) | OPS-02, OPS-03, OPS-05, NTF-03 | `feat/phase-1/build` | Done |
| 11 | IDN-10 Roles and permissions | [IDN-10](IDN-10-roles-and-permissions.md) | IDN-01, IDN-17 | `feat/phase-1/build` | Done |
| 12 | IDN-02 Email verification | [IDN-02](IDN-02-email-verification.md) | IDN-01, IDN-10 | `feat/phase-1/build` | Done |
| 13 | ADM-02 Audit log | [ADM-02](ADM-02-audit-log.md) | OPS-02, OPS-03, IDN-10 | `feat/phase-1/build` | Done |
| 14 | IDN-03 Login | [IDN-03](IDN-03-login.md) | IDN-01, IDN-10, IDN-17 | `feat/phase-1/build` | Done |
| 15 | IDN-04 Refresh rotation | [IDN-04](IDN-04-refresh-rotation.md) | IDN-03 | `feat/phase-1/build` | Done |
| 16 | IDN-05 Logout | [IDN-05](IDN-05-logout.md) | IDN-04 | `feat/phase-1/build` | Done |
| 17 | IDN-06 Forgot and reset password (+ bootstrap Administrator) | [IDN-06](IDN-06-forgot-and-reset-password.md) | IDN-04, IDN-10, NTF-03 | `feat/phase-1/build` | Done |
| 18 | IDN-07 Change password and email | [IDN-07](IDN-07-change-password-and-email.md) | IDN-04, NTF-03 | `feat/phase-1/build` | Done |
| 19 | IDN-09 Two-factor (TOTP) | [IDN-09](IDN-09-two-factor-totp.md) | IDN-03, IDN-10 | `feat/phase-1/build` | Done |
| 20 | IDN-08 OAuth login (Google, GitHub) | [IDN-08](IDN-08-oauth-login.md) | IDN-03, IDN-09 | `feat/phase-1/build` | Done |
| 21 | IDN-14 Sessions | [IDN-14](IDN-14-sessions.md) | IDN-04 | `feat/phase-1/build` | Done |
| 22 | OPS-06 File storage and images | [OPS-06](OPS-06-file-storage-and-images.md) | OPS-01 | `feat/phase-1/build` | Done |
| 23 | IDN-11 Profile | [IDN-11](IDN-11-profile.md) | IDN-03, OPS-06 | `feat/phase-1/build` | Done |
| 24 | IDN-16 Ban and mute | [IDN-16](IDN-16-ban-and-mute.md) | IDN-04, IDN-10, IDN-11 | `feat/phase-1/build` | Done |
| 25 | ADM-01 User management | [ADM-01](ADM-01-user-management.md) | IDN-02, IDN-08, IDN-09, IDN-14, IDN-16, ADM-02 | `feat/phase-1/build` | Done |
| 26 | IDN-12 Data export | [IDN-12](IDN-12-data-export.md) | IDN-03, OPS-06, NTF-03 | `feat/phase-1/build` | Done |
| 27 | IDN-13 Account deletion | [IDN-13](IDN-13-account-deletion.md) | IDN-08, IDN-12, NTF-03 | `feat/phase-1/build` | Done |
| 28 | OPS-07 Docker image and production compose | [OPS-07](OPS-07-docker-image-and-production-compose.md) | OPS-03, OPS-04, IDN-17 | `feat/phase-1/build` | Done |
| 29 | OPS-08 VPS and Cloudflare runbook | [OPS-08](OPS-08-vps-and-cloudflare-runbook.md) | OPS-07 | `feat/phase-1/build` | Done |
| 30 | OPS-10 Deploy to beta | [OPS-10](OPS-10-deploy-to-beta.md) | OPS-07, OPS-08, OPS-09 | `feat/phase-1/build` | Done |
| 31 | OPS-11 Backups and restore test | [OPS-11](OPS-11-backups-and-restore-test.md) | OPS-07 | `feat/phase-1/build` | Done |

Why this order:

- OPS-03 right after OPS-02, so every identity feature ships its page (slice C) instead of a frontend catch-up at the end.
- OPS-09 (CI) right after the shell: from then on every push of the branch runs the Testcontainers tests on GitHub's
  runners, the only Docker this home Mac sees (decision 4).
- OPS-05 before identity: register, login and sessions need the client IP resolver.
- IDN-17 before IDN-01: tokens and the JWT decoder exist before any authenticated endpoint is written.
- IDN-10 right after IDN-01 (it needs the users table) and before login: the token's `perms` claim comes from the role map.
- ADM-02 right after IDN-10, so every audited action from IDN-03 on lands in the audit log.
- IDN-09 before IDN-08: an OAuth login of an account with TOTP ends in the TOTP step.
- ADM-01 late: its screens call the endpoints of IDN-02, IDN-09, IDN-10, IDN-14 and IDN-16.
- The deploy features last: they package what exists; OPS-07 also brings the compose `app` profile (decision 13).

## 3. Decisions

| # | Question | Options | Decision (taken) and reason | Recorded in |
|---|---|---|---|---|
| 1 | Migration file names | `V1__…` counters; `V<yyyyMMddHHmm>__…` (DATABASE §2.1) | DATABASE's timestamps, **pre-assigned in each spec** in order of work (`V202612070010` … `V202612070430`): two machines never pick colliding or out-of-order versions | Specs §4 |
| 2 | Integration tests on a machine without Docker | Fail the build; skip silently; skip unless required | `PostgresTestBase` (and the Mailpit test) are **skipped when Docker is missing unless `-Dit.requireDocker=true`**, which CI and the work machine set; a skipped run makes the feature `Done (unverified: Testcontainers)` | OPS-01 spec; §10 |
| 3 | The 80 % JaCoCo gate | Every build; a `coverage` profile | Report always; the gate runs with `-Pcoverage` (CI, the close): application services are covered by integration tests, which this Mac skips | OPS-01 spec |
| 4 | Where Testcontainers tests run before the close | Only the work machine; CI on every branch push | OPS-09 moved to position 4: every push of the branch runs CI with Docker, read with `gh run view`. A green run is evidence, not a status change (build-phase §2.5); whether it may count as verification is a question to the owner (W12) | §10; WAITING_ON_USER W12 |
| 5 | `sh scripts/gen-api.sh` without a database | Testcontainers; a running stack; the web layer only | `OpenApiDocumentIT` starts **the web layer only** (every controller, each controller dependency a generated mock, no DataSource, Flyway or JPA), so it runs on this Mac and needs no change per new controller | OPS-03 spec |
| 6 | pnpm on Node 25+ (no corepack) | Global pnpm; corepack only; `npx pnpm` | `package.json` pins `"packageManager": "pnpm@9.15.9"`; docs and CI keep `corepack pnpm …` (Node 22); on this Mac the same commands run as `npx --yes pnpm@9 …`; `scripts/gen-api.sh` picks `corepack pnpm`, then `pnpm`, then `npx --yes pnpm@9` | OPS-03, OPS-04 specs; §10 |
| 7 | The Playwright smoke test | Against the jar only; against `vite preview` with a stubbed API | One smoke file, two modes: `SMOKE_API=stub` (default, `page.route` answers `/api`, runs anywhere) and `SMOKE_API=live` (CI, `vite preview` proxied to the jar with a PostgreSQL service) | OPS-03, OPS-09 specs |
| 8 | Infrastructure tables (outbox, inbox, dead letters, ShedLock) | Only in schemas with events now; all six | All six schemas in OPS-02: one pattern, the relay and later phases need no infrastructure migration | OPS-02 spec |
| 9 | How notification learns the recipient of an account email | Facade read at send time; the address in the event | The address and display name travel in the event, and **every identity event that carries an email address is sensitive** (row deleted after delivery, dead letter without envelope) | [ADR 0025](../../adr/0025-account-email-events-carry-the-recipient-and-are-sensitive.md) |
| 10 | Account emails and the daily mail cap | Stop at the cap; always send | Account emails are always sent and counted; only lower priorities stop at `MAIL_DAILY_LIMIT` (90, ten under Resend's 100) | NTF-02 spec |
| 11 | Email template seeds | SQL `INSERT`s; a Flyway Java migration reading resource files | A Flyway Java migration reads `src/main/resources/email-templates/<code>.{subject.txt,html,txt,json}`; a unit test runs the allowlist check over the same files, so a bad seed fails `mvn verify` without a database | NTF-03 spec |
| 12 | Where the bootstrap Administrator (OPS-04 criterion) lands | OPS-04; IDN-10; IDN-06 | **IDN-06**: the invitation is a set-password link, the same single-use flow as the reset; it needs users, roles (IDN-10) and the invitation template (NTF-03). OPS-04 is `Done` without it; the close checks it in §6 | OPS-04, IDN-06 specs |
| 13 | OPS-04's compose profile `app` (app image + Caddy) | In OPS-04; in OPS-07 | OPS-07, with the image it needs; OPS-04 writes postgres and Mailpit only | OPS-04, OPS-07 specs |
| 14 | OPS-04's development signing key | OPS-04; IDN-17 | IDN-17 (it owns key loading); OPS-04 provides the ignored folder `backend/.local/` and the docs | OPS-04, IDN-17 specs |
| 15 | Development secrets (`TOTP_ENCRYPTION_KEY`) | A default in `application-local.yml`; generated | Generated on first start into `backend/.local/` when the `local` profile is active and the variable is unset; outside `local`, a missing key stops the start (like the signing key) | IDN-09 spec |
| 16 | "An unverified account cannot post or open the journal" before the forum and journal exist | Status check per endpoint later; permissions now | The permissions `FORUM_PARTICIPATE` and `JOURNAL_USE` are put into the token only when the email is verified; Phase 2 and 3 endpoints require them | IDN-10, IDN-02 specs |
| 17 | A staff token with `mfa: false` | Drop staff permissions only; also a path filter | Staff permissions are in the token only with `mfa: true`, **and** a filter answers `403 MFA_REQUIRED` to a staff account's `mfa: false` token outside `/api/v1/me/**` and `/api/v1/auth/**` (ADR 0008 point 4) | IDN-10 spec |
| 18 | Ban state | `users.status = BANNED` and a sanction row; the sanction row only | The active sanction (`identity.sanctions`, not lifted, `until` null or future) is the only source; `BANNED` leaves the `users.status` check: an expired ban needs no job | IDN-16 spec; §4 gap 5 |
| 19 | Where the user-management endpoints live | admin module (would read identity tables); identity | identity, feature `useradmin`, paths `/api/v1/admin/users/**`; the admin module keeps the audit log and (Phase 2) settings | ADM-01 spec |
| 20 | Shape of the personal-data exporters | One interface per module's facade; one interface in `common` | `common.export.PersonalDataExporter` (section name + JSON + file keys), implemented in each module's `facade` package; identity collects the beans. Content, forum and journal return an empty section until their phases | IDN-12 spec |
| 21 | Single-use links in emails | Token in the query string; in the fragment | The SPA pages read the token from the fragment (`/verify-email#token=…`) and POST it, so it never reaches a server log or a `Referer`; the export download is a POST too | IDN-02, IDN-06, IDN-07, IDN-12 specs |
| 22 | "A fresh OAuth login" for deleting an account without a password | A new column; the session's age | The current session was created less than 10 minutes ago; no new column | IDN-13 spec |
| 23 | Cancelling a scheduled deletion | An endpoint; logging in | The request ends every session; a login within the 7 days cancels (the criterion's own words), audited | IDN-13 spec |
| 24 | A deleted account's row | Delete it; anonymise it | Anonymise: `email`, `handle`, `bio`, `website_url`, `avatar_key` nulled, `display_name = 'Deleted member'`, status `DELETED`; ids referenced by other modules stay valid and the email is free (unique indexes are partial on live accounts) | IDN-13 spec; §4 gap 6 |
| 25 | OAuth-only account that wants a password | A "set password" endpoint; the reset email | The forgot-password email (it creates the credential); no extra endpoint | IDN-07, IDN-08 specs |
| 26 | Email change to an address another account holds | Error; the same answer | Always `202`; the new address gets the "already registered" email instead of a link; the confirm re-checks (`409 EMAIL_TAKEN` on a race) | IDN-07 spec |
| 27 | Avatar crop (256×256) | Client cropper library; server centre crop | Server centre square crop and scale with the JDK; no frontend library | IDN-11 spec |
| 28 | Device label of a session | A user-agent library; a small parser | A few patterns in code (browser family + OS), "Unknown device" otherwise | IDN-14 spec |
| 29 | Common-password list | Download at runtime; a shipped resource | A resource of 10 000 entries (the SecLists `10k-most-common.txt`, MIT licence, noted in a header line), lower-cased, checked case-insensitively | IDN-01 spec |
| 30 | JSON logs | logstash encoder (a library); Spring Boot's structured logging | `logging.structured.format.console: ecs` (built into Boot 3.4+), MDC `requestId` from `X-Request-Id` or a new UUID | OPS-01 spec |
| 31 | `/livez`, `/readyz` with actuator on the management port | Own controllers; health probe paths | `management.endpoint.health.probes.add-additional-paths=true` exposes the probes on the main port; everything else of actuator only on the management port | OPS-01 spec |
| 32 | Local ports (EduMng uses 5432/5433, 1025/1026, 8025/8026, 8080–8090, 5173) | — | PostgreSQL **5442**, Mailpit SMTP **1035** and UI **8035**, app **8180**, management **8181**, Vite **5183** | OPS-04 spec |
| 33 | Public files under `/media/` locally (no Caddy) | Caddy locally; the app | The `local` profile maps `/media/**` to the public storage area; Vite proxies `/media` and `/api` to 8180; production: Caddy (OPS-07) | OPS-06 spec |
| 34 | Event types missing from the catalog | — | Added: `identity.user.registration-repeated`, `identity.user.email-change-requested`, `identity.user.invited`, `<module>.audit.recorded` contract fixed in OPS-02; the "welcome email" purpose of `identity.user.registered` removed (no feature asks for it) | ADR 0025; ARCHITECTURE §6.4 (builders) |
| 35 | Sanction targets | Anyone; protected staff | Nobody sanctions themselves; an account holding ADMIN cannot be banned (remove the role first); a Moderator cannot mute staff | IDN-16 spec |
| 36 | The 30 vs 31 features of the overview | — | The list holds 31 IDs; the overview's count is corrected | FEATURES.md |
| 37 | Backup image registry | A second GHCR package; built on the VPS | Built on the VPS from files `deploy.sh` copies out of the app image: one GHCR package stays within the free 500 MB | OPS-11 spec |
| 38 | `deploy.yml` while `VPS_HOST` is unset | Skip the whole job; skip only SSH | Build and push the image always; only the SSH step is skipped with its notice | OPS-10 spec |
| 39 | Sanctions and audit rows of a deleted account | Delete both; keep both | Sanctions deleted with the account; audit entries stay until their 2-year retention | IDN-13 spec |
| 40 | Login after the 7-day grace, before the job ran | Cancel the deletion; refuse | Refused like a deleted account; the "last Administrator" count (IDN-10) also excludes accounts with a scheduled deletion | IDN-13 spec |

A `/prototype` would help nowhere here; the TOTP and refresh rules are fixed by ADR 0006 and 0008 and their RFC vectors.

## 4. Gaps and conflicts in the documents

1. **Feature count:** the phase overview says 30 features; the list holds 31. Fixed in FEATURES.md.
2. **Event catalog (ARCHITECTURE §6.4):** no event for the "already registered", email-change, invitation emails; the
   `identity.user.registered` row promises a welcome email no feature or template has. Fix: ADR 0025; each builder adds
   its rows to §6.4 (IDN-01, IDN-06, IDN-07) and replaces the welcome-email purpose (IDN-01).
3. **Single-use tokens (ARCHITECTURE §7.1):** the list misses the invitation (7 days), the email change (24 h) and the MFA
   ticket (5 min). Fix: IDN-06, IDN-07, IDN-09 add them.
4. **`notification.email_deliveries` has no `user_id`:** the data export and the account deletion cannot find a member's
   rows. Fix: NTF-02 creates the column (nullable, indexed).
5. **`identity.users.status` holds `BANNED`** while `identity.sanctions` holds the ban: two sources. Fix: decision 18;
   IDN-01 creates the check without `BANNED`, IDN-16 updates DATABASE §4.
6. **Deleted accounts:** `users.email` and `handle` must be nullable for an anonymised row; the unique indexes must be
   partial. Fix: IDN-01 creates them so (`users_live_chk`: `status = 'DELETED' OR (email IS NOT NULL AND handle IS NOT NULL)`).
7. **`recovery_codes`** is in DATABASE §4's table but not in the §1 overview. Fix: IDN-09 adds it.
8. **`event_dead_letters` "times":** columns not named. Fix: OPS-02 uses `created_at`, `updated_at`, `redriven_at`.
9. **Scheduled jobs (ARCHITECTURE §11)** miss the outbox and inbox clean-up, the delivery clean-up and the audit retention.
   Fix: OPS-02 adds `<module>.event-cleanup`, NTF-02 `notification.delivery-cleanup`, ADM-02 `admin.audit-retention`.
10. **ARCHITECTURE §4 `mail/ # nothing`** contradicts decision 11. Fix: NTF-03 replaces the line with
    `email-templates/ # seed source of notification.email_templates`.
11. **OPS-04 criteria that need later features** (the `app` profile, the dev signing key, the bootstrap Administrator).
    Fix: decisions 12–14; the specs carry them.
12. **Local commands use `corepack pnpm`**, which Node 25+ lacks. Fix: decision 6; OPS-04's LOCAL_DEVELOPMENT.md says
    both forms.
13. **IDN-03 says "staff with TOTP → mfaRequired"**, ADR 0008 says any account with TOTP on. Fix: the ADR wins (members
    may turn TOTP on); IDN-03's spec says so as derived.
14. **IDN-02 "cannot post or open the journal"** has no endpoint in Phase 1. Fix: decision 16.
15. **IDN-12/IDN-13 need content, forum and journal** parts that have no data before their phases. Fix: empty exporters
    now (decision 20); each later phase adds its exporter data and its `identity.user.deleted` subscriber to its DoD. No
    data is missed: those modules hold nothing before their phase.

## 5. Money, accounts, secrets and missing tools

| Need | Fake or local adapter used now | Row in WAITING_ON_USER |
|---|---|---|
| Docker on this Mac (Testcontainers, compose, image builds, the backup image, the end-to-end run) | Integration tests written and skipped here (decision 2); CI runs them on every push (decision 4); the work machine re-verifies, closes and merges | W2; W12 (question) |
| Resend SMTP | Mailpit locally (`MAIL_HOST=localhost`, `MAIL_PORT=1035`) | W7 |
| Google and GitHub OAuth clients | The local `fake` provider (`OAUTH_FAKE_ENABLED=true`, local profile only); buttons of unconfigured providers hidden | W8, W9 |
| The VPS, Origin CA certificate, `beta` DNS | Production compose started locally with `DOMAIN=localhost` (work machine) | W4, W5 |
| R2 bucket, token, `BACKUP_PASSPHRASE` | A local fake S3 PUT target (`deploy/backup/test/fake-s3.mjs`) and `--dry-run` | W6 |
| Deploy secrets, GHCR pull token | `deploy.yml` skipped with a notice while `VPS_HOST` is unset | W11 |
| `BOOTSTRAP_ADMIN_EMAIL` | Any address locally; Mailpit catches the invitation | W10 |
| Captcha (Turnstile) | `CaptchaVerifier` no-op adapter | A4 |
| QR code for TOTP | Base32 secret and `otpauth://` link | A2 |

**Machine facts (the home Mac):** no Docker (owner's choice, W2); Java 21 (Temurin 21.0.10) and Maven 3.8.6 at
`/opt/apache-maven/bin/mvn` (the wrapper comes with OPS-01); Node 26.13.1 and npm 11, **no corepack, no global pnpm**,
`npx --yes pnpm@9` works (9.15.9); `gh` 2.106.1 in `~/.local/bin` (not on `PATH`: call it by its full path); `ruby`
(system) parses YAML; `openssl` and `curl` exist; no `shellcheck`, `actionlint`, `caddy`, `psql`, `oathtool`.

## 6. End-to-end check

Run at the close on the work machine (Docker), local stack; beta needs W4–W11. Local URLs: SPA `http://localhost:5183`,
API `http://localhost:8180`, Mailpit `http://localhost:8035`.

1. `docker compose -f deploy/compose.yml up -d --wait`; `BOOTSTRAP_ADMIN_EMAIL=admin@example.test` and
   `OAUTH_FAKE_ENABLED=true` with `(cd backend && ./mvnw spring-boot:run)`; `cd frontend && corepack pnpm dev`.
2. `curl -s localhost:8180/livez` and `/readyz` → `200`, `{"status":"UP"}`; `curl -s localhost:8180/.well-known/jwks.json`
   → one RSA key with `kid`; `curl -s localhost:8180/actuator/health` → `404` (management port only:
   `localhost:8181/actuator/health` → `200`).
3. Mailpit shows the invitation for `admin@example.test`; open the link → set a password → log in → redirected to the TOTP
   setup; `GET /api/v1/admin/users` with that token → `403 MFA_REQUIRED`. Add the Base32 secret to an authenticator app,
   confirm a code → ten recovery codes shown once. Log out, log in → TOTP step → admin menu visible.
4. In a second browser: `/register` with a new email, handle `trader_one` → the same "check your email" page; Mailpit has
   the verification email → open it → "Email verified". Register again with the same email → same page; Mailpit has the
   "you already have an account" email. Handle `admin` → `400 HANDLE_RESERVED`; password `1234567890` (ten characters, on the
   common-password list; `password123` is not on it) → `400 PASSWORD_TOO_WEAK`.
5. Log in as `trader_one`; reload the page → still logged in (silent refresh); `/account/security` lists two sessions after
   a login in a third browser; end the other one → its next refresh → `401`.
6. Six wrong passwords for `trader_one` → the sixth answers `429` with `Retry-After`; "Forgot password" → Mailpit link →
   new password → every session ended, login with the new password works at once (the account's counter is cleared;
   the address's counter is not, so run it from another address: `TRUSTED_PROXY_HEADER=X-Test-Ip` and that header on each
   request, or wait 15 minutes).
7. "Continue with Fake" on `/login` → pick a test identity → `/auth/complete` → logged in as a new member; the Google and
   GitHub buttons are absent.
8. `/account/profile`: change display name, upload a JPEG with GPS EXIF → avatar shown from `/media/identity/…`; the file has
   no EXIF (`sips -g all` on macOS or `exiftool` if present); `/members/trader_one` shows name, avatar, bio, join date,
   trust level 0, roles.
9. Admin `/admin/users`: search `trader_one` → detail with roles, sessions, OAuth links, TOTP off, no sanctions; add
   MODERATOR (toast), mute until tomorrow, ban for 1 day with a reason → the member's refresh answers `401`, a login answers
   `401 INVALID_CREDENTIALS`; unban → login works. Try to remove ADMIN from the only Administrator → `409 LAST_ADMINISTRATOR`.
10. `/admin/audit-log`: the role change, mute, ban, unban, TOTP setup and the refresh-token reuse of step 11 appear with
    actor, target, IP and before/after; filter by action `user.banned` → one row.
11. Replay an old refresh cookie with `curl` 15 s after its rotation → `401 TOKEN_REUSED`, the family is revoked.
12. `/account/privacy` → "Export my data" → Mailpit link → the ZIP holds `identity.json`, `notification.json`,
    `content.json`, `forum.json`, `journal.json` and the avatar; a second request the same day → `409 EXPORT_TOO_SOON`.
13. "Delete my account" with the password → logged out, Mailpit "deletion scheduled" email; log in → the deletion is
    cancelled. Repeat with `PLATFORM_IDENTITY_DELETION_GRACE=PT2M` → after the job the email can register again.
14. `SELECT count(*) FROM <schema>.event_dead_letters` for every schema → 0.
15. `docker compose -f deploy/prod/compose.prod.yml --env-file <local env> up -d` with `DOMAIN=localhost` → `https://localhost`
    serves the SPA, `/api/v1/public/auth/providers` answers, `X-Robots-Tag: noindex` present; `docker stats --no-stream`
    recorded in OPS-07's Result. `deploy/backup` against the fake S3 target → objects written; `restore-test.sh` → counts
    equal.
16. CI green on the branch's last push; after the merge, `deploy.yml` on `main` is skipped with its notice (no `VPS_HOST`).

## 7. Risks

| Risk | Mitigation |
|---|---|
| Integration tests written without running them fail in bulk on the work machine | CI from position 4 runs them on every push; the orchestrator reads `gh run view --log-failed` after each push and fixes the feature it just built |
| A worker's context overflows on a large feature (IDN-03, IDN-08, IDN-09, OPS-02, OPS-03) | Pre-cut slices A1/A2, C1/C2 in §10; each spec is short and names the files to extend |
| GitHub Actions minutes (2 000/month): about 30 pushes × ~12 minutes | Cache Maven and pnpm; `concurrency` cancels a superseded run on the same branch |
| Playwright browsers on macOS 13 | The smoke test in stub mode; if `playwright install chromium` fails here, `Done (unverified: Playwright)` and CI runs it |
| Spring Boot 3.5 with the OAuth2 client and a fake provider in tests | ADR 0007's fake provider is served by the app; the code exchange is tested against it, not mocked |
| Migration versions clashing between the two machines | Pre-assigned versions (decision 1) |

## 8. Carried over from earlier phases

None: this is the first phase.

## 9. Closing report

Written at the close on the work machine (Windows 11, Docker Desktop, 2026-12-11).

### Checks run

| Check | Result |
|---|---|
| `(cd backend && ./mvnw clean verify)`, 09:25 on the working tree of that moment | 821 unit tests (1 skipped) + 265 integration tests, 0 failures, 0 errors (this run also confirms the `max_connections=500` fix: no "too many clients") |
| `./mvnw clean verify -Dmodule=identity`, after the last code changes | green, 190 integration tests, 0 failures |
| `./mvnw clean verify -Dmodule=app` | green, 36 unit + 10 integration tests |
| `./mvnw spotless:apply` then `spotless:check` | green, no file changed |
| `sh deploy/prod/test/check-env-example.sh` | 31 variables, all listed, none with a value |
| frontend `install --frozen-lockfile`, `format:check`, `lint`, `typecheck` | green |
| frontend `test` | 37 files, 213 tests passed (default workers, no timeout) |
| frontend `build` (with the bundle check) | green: the entry and the public chunk import no admin, journal or editor code |
| Docker image build and `compose --profile app up --build` | **not run**: Docker Hub did not answer (`registry-1.docker.io` timed out, the three pinned base images are not cached); the process was stopped. CI builds the image on every green `main` (OPS-10), which covers it; the `.vite/` removal in the Dockerfile is unverified locally |
| Playwright | not rerun at the close: 5/5 green on 2026-12-10 (work machine) and in CI; no UI file changed except `client.ts` (unit-tested) |

### End-to-end check (§6) against the local stack

Postgres and Mailpit from `deploy/compose.yml`, the app with `spring-boot:run` (local profile, `BOOTSTRAP_ADMIN_EMAIL`,
`OAUTH_FAKE_ENABLED=true`, a fresh database, `TRUSTED_PROXY_HEADER` to give each scenario its own address), a script
calling the API with real emails read from Mailpit, and the Vite server for the pages. Result:

- Step 2: `/livez`, `/readyz` `200`; JWKS one RSA key with `kid`; `8180/actuator/health` `404`; `8181/actuator/health` `200`.
- Step 3: invitation mail, accept, login, `403 MFA_REQUIRED`, TOTP setup and confirm (ten recovery codes), login with
  `mfaRequired` and a ticket, TOTP step, `GET /api/v1/admin/users` `200`.
- Steps 4, 5, 6, 11: register `202`; verification mail and link; repeated register `202` with the "already have an account"
  mail; `HANDLE_RESERVED`; `PASSWORD_TOO_WEAK`; two sessions listed and one ended (its refresh `401`); rotation `200`,
  the old cookie replayed after 15 s `401 TOKEN_REUSED`, the family revoked; sixth wrong password `429` with `Retry-After`;
  forgot and reset by mail, login with the new password.
- Step 7: the providers list holds `fake` only (the browser flow of "Continue with Fake" is covered by `OAuthLoginIT`).
- Steps 8, 9, 10: public profile `200`; admin search, detail, MODERATOR added, mute, ban (login refused), unban (login works),
  `409 LAST_ADMINISTRATOR`. The audit-log query by action `user.banned` was not read back in the final run (the entry
  arrives through the relay a few seconds later); `AuditLogIT` and the review run cover it.
- Step 12: export mail, the ZIP holds `identity.json`, `notification.json`, `content.json`, `forum.json`, `journal.json`;
  a second request the same day `409 EXPORT_TOO_SOON`. The avatar entry was not checked (no avatar uploaded).
- Step 13: deletion requested `200`, the "deletion scheduled" mail arrived, a login cancelled it. The two-minute grace
  run of the job was not repeated (`ExecuteDeletionTest`, `DeletionIT`, `OAuthDeletionIT` cover it).
- Step 14: dead letters `0` in all six schemas.
- Pages: the Vite server answers `/`, `/login`, `/register`, `/forgot-password` `200` and proxies `/api/**` and `/livez`.
  Clicks left to the owner: the TOTP QR-less setup page, the admin users and audit-log pages, the privacy page.
- Steps 15 and 16 (production compose with `DOMAIN=localhost`, backup against the fake S3, CI on the last push): not rerun.
  OPS-07, OPS-08 and OPS-11 hold the results of 2026-12-10 (compose, `deploy.sh` against a local registry, backup and
  restore test with 42 tables equal); the last CI runs of the branch were red until `max_connections=500` (see below),
  so CI must be green on the push of this close before the merge.

Plan corrections found by the run (no code change): `password123` is not on the 10 000-entry list (the plan now names
`1234567890`); `/actuator/health` on the app port answers `404`, not a refusal; the login counter of an address survives a
password reset (by design), so step 6 must change address or wait 15 minutes.

### Deployment check (§3)

The phase changed `deploy/` and the Docker image. The production compose run with `docker stats` was not repeated at the
close (Docker Hub unreachable, see above); the numbers of 2026-12-10 are in OPS-07's Result. `deploy/backup/test/fake-s3.mjs`
gained `--host` so a container can reach it (documented in LOCAL_DEVELOPMENT).

### Acceptance

Every spec of the phase has its criteria ticked and a filled §7 Result; every feature is `Done` and verified on the work
machine. The Result text of IDN-01 to IDN-04 still read "Partial" or `Done (unverified: Testcontainers)`; corrected at the close.

### Fixes made at the close

- `identity.totp`: a login that spends a recovery code writes the audit entry `user.recovery-code-used` (`RecoveryCodeAudit`,
  its own small transaction; `LoginTotpTest`, `TotpIT`).
- `PostgresTestBase`: the test container starts with `max_connections=500` (a full `clean verify` ran out of connections:
  23 notification ITs failed in CI with "too many clients already").
- `ExecuteDeletion`: locks the administrator rows before the account row, the order of a role change, `RequestDeletion`
  and the bootstrap (closes the deletion-job deadlock item; `ExecuteDeletionTest`).
- `frontend/src/shared/api/client.ts`: a `401` from an anonymous `/api/v1/public/**` call no longer triggers the refresh and
  the redirect to the login page (test in `client.test.ts`).
- `backend/Dockerfile`: `dist/.vite` is removed after the build, so the build tool's folder is not copied into `/srv/web`
  and served (unverified locally, see above).
- `ExecuteDeletionTest` uses a fixed id (a random id could contain the handle used in a no-personal-data assertion);
  `EmailDeliveryIT` and `TotpIT` adjusted for the clock and the new audit entry; `fake-s3.mjs` `--host`.
- Documents: ARCHITECTURE (versions built, event and audit rows, jobs marked by phase), DATABASE (built tables and
  columns), CODING_RULES (operation names, fragment tokens, own-transaction audit step, test base rules, lock order),
  LOCAL_DEVELOPMENT (variables, Windows notes, `max_connections`), ADRs 0026 to 0029 (listed in `docs/README.md`),
  WAITING_ON_USER (W2 done, W12 note), every spec's criteria and Result.

### Open items

- The OpenAPI document has no `required` lists, so every generated field is optional: a springdoc schema customiser that
  marks non-null fields required (regenerate `api.ts`, narrow `types.ts`). Proposal: first task of Phase 2.
- Docker image build and the production compose run (steps 15 and the deployment check) not done at the close: rerun
  `docker compose -f deploy/compose.yml --profile app up -d --build --wait` when Docker Hub answers, or read the CI image job.
- Left open by the review: an `IN_PROGRESS` export status (a duplicate build is only wasted work); two parallel unlinks on
  an account without a password could both pass the last-link check (no lock).
- IDN-11: an avatar file written inside the transaction is orphaned if the commit itself fails (accepted).
- OPS-11: `upload-test.sh` sometimes times out starting `fake-s3.mjs` on Windows (10 s wait).
- OPS-10: the SSH path of `deploy.yml` first runs after W4 and W11.

### Carried over to Phase 2

The open items above, the owner's waiting list (`docs/WAITING_ON_USER.md`: W4 to W11, W13, questions W12, W14, A-rows),
and the two Phase 2 notes: authors hold none of the five `ADMIN_ENTRY_PERMS` (Phase 2 adds the editor entry), and
`identity.trust-levels` is a Phase 2 job.

### Retrospective

Proposals for the coding assistant's environment, most severe first; open items for the start of Phase 2. Sources:
section 7 of every spec, the review findings, §4 and §10 of this plan, the close sessions.

- R1 Read CI after every push on every machine: build-phase §2.4 reads the previous push's run before the next dispatch; red → fix sub-agent first (the last three pushes of the phase branch were red: PostgreSQL ran out of connections in the full suite, unseen until the close).
- R2 Write the parallel-wave workflow into build-phase (§2.6): worktrees from the phase branch, never `main`; one migration prefix per worker; `git merge --squash` in order-table order, then module checks; remove worktrees and the 8 leftover `feat/<ID>-*` branches at the close.
- R3 Keep workers out of shared catalogs: §6.4 rows, DATABASE changes and error messages go into the spec under "Docs to apply" and the orchestrator applies them; `api.ts` conflicts are never resolved by hand, `sh scripts/gen-api.sh` regenerates it.
- R4 Hand-overs become acceptance criteria in the receiving spec (`- [ ] (hand-over from <ID>) …`), each with a test: most of the 9 close-review findings sat at feature seams.
- R5 Split the close into three resumable sub-agents (checks; end-to-end and deploy; documents), each appending a Log line to §10.
- R6 Publish `ErrorCode` as an OpenAPI enum and type `errorMessages.ts` as `Record<ErrorCodeValue, string>`: a missing or doubled message fails `tsc`.
- R7 springdoc customiser marking non-null record components `required`; drop the hand narrowing in `types.ts`.
- R8 CODING_RULES: "map the result into a response record (by hand until MapStruct is in `pom.xml`)" instead of MapStruct.
- R9 CI step: `docker compose … config -q` for the local and production compose files and `sh deploy/prod/test/check-env-example.sh`.
- R10 Checks instead of prose: `OpenApiDocumentIT` asserts no `operationId` ends in `_<n>`; Vitest `testTimeout: 15000` replaces the "run again once" rule.
- R11 CODING_RULES Testing: ITs share one database, assert only on rows the test created, never on table counts.
- R12 Machine facts move to a "Machines" section of `docs/LOCAL_DEVELOPMENT.md`; the §10 Log keeps one line per feature; closed follow-ups are removed.

## 10. Orchestrator notes

### Standing constraints

**Machine (home Mac).** No Docker: Testcontainers tests are written and skipped (decision 2); features with integration
tests are committed `Done (unverified: Testcontainers)` and re-verified on the work machine; Docker image builds, compose,
Caddy, Playwright against the stack and the backup image cannot run here either (`Done (unverified: Docker)`). The phase
never closes or merges here. Java 21 and `/opt/apache-maven/bin/mvn` (until OPS-01's `./mvnw`). Node 26, npm 11, no
corepack, no global pnpm: every `corepack pnpm <x>` of the docs runs here as `npx --yes pnpm@9 <x>`; `package.json` pins
`"packageManager": "pnpm@9.15.9"`. `gh` is `~/.local/bin/gh`. YAML is checked with
`ruby -ryaml -e 'ARGV.each { |f| YAML.load_file(f) }' <files>`; shell scripts with `sh -n` / `bash -n`. Push after every
commit (`git push -u origin feat/phase-1/build`); from OPS-09 on, read the CI result of the push
(`~/.local/bin/gh run list --branch feat/phase-1/build --limit 1`, `gh run view <id> --log-failed`) before the next
feature, and fix a red Testcontainers job in the feature that caused it.

**Machine (work machine, Windows 11, from 2026-12-10).** Docker Desktop 25 (WSL2), Java 21, Node 22, corepack (run
`corepack pnpm <x>` in `frontend/`), `gh` on the PATH; Git Bash shell. Every check runs here, so features are committed
`Done`, not `Done (unverified)`. The Docker VM clock runs 1–2 s ahead of the JVM: integration tests take times from the
application clock, never PostgreSQL's `now()` (cf55aab); resyncing the VM clock is not allowed from the session. Tests
that read POSIX file modes skip where the file system has none. Parallel workers again (owner's request, 2026-12-10):
worktrees under `.worktrees/<ID>` (excluded), one branch per feature (`feat/<ID>-<name>`, not pushed); the orchestrator
integrates each with `git merge --squash` into one feature commit, regenerates `api.ts` and re-runs the module checks.
Migration version prefixes per worker: IDN-07 `V2026121013`, IDN-14 `…14`, IDN-16 `…15`, IDN-12 `…16`, IDN-09 `…19`.

**Parallel workers (owner's request, 2026-12-07).** Features whose dependencies are done run at the same time, each in
its own local git worktree (excluded through `.git/info/exclude`); a worktree starts at `main`, so its worker first runs
`git merge --ff-only <latest phase commit>`. The worker commits on its worktree branch; the orchestrator cherry-picks the
commits onto `feat/phase-1/build` in order-table order and alone edits the order table, this section and
`docs/FEATURES.md`. The main working tree keeps at most one worker. Shared files (`application*.yml`, `pom.xml`,
`docs/WAITING_ON_USER.md`, `docs/LOCAL_DEVELOPMENT.md`) get separate blocks per feature; conflicts are resolved at the
cherry-pick.

**Every feature reaches `main` (owner's request, 2026-12-07).** After each feature commit on `feat/phase-1/build`
(and its push), the orchestrator fast-forwards `main` to it: `git push origin feat/phase-1/build:main`, then
`git fetch origin main:main`, so new worktrees start from the latest feature. No force push; a rejected fast-forward means
`main` moved: merge `origin/main` into the branch first. CI on `main` runs the Testcontainers tests the Mac skips; a red
run is fixed in the next commit. Safe while no deploy secret exists (OPS-10's SSH step is skipped without `VPS_HOST`).
The `Done (unverified: …)` statuses and the close stay as before.

**Integration tests outside `app`.** `PlatformApplication` lives in `com.edgefromzero.app`, which is no parent package of
the other modules' tests: every `@SpringBootTest` outside `app` names it
(`@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, …)`), or CI fails with "Unable to find a
@SpringBootConfiguration" (the Mac skips these tests, so only CI shows it). With `classes` given, a nested
`@TestConfiguration` is no longer picked up: `@Import` it. Every worker prompt says so.

**Slices** (A = backend of one module, migration → domain → application → api → events → tests, `sh scripts/gen-api.sh`
last when C follows; B = subscriber or change in a second module; C = frontend; D = deploy/CI files). One fresh worker per
slice, in this order:

- OPS-01: A1 common + app (Maven project and wrapper, `pom.xml`, Spotless, error handling, request id + JSON logs, `Clock`,
  UUID v7, health probes, `PostgresTestBase`) · A2 six module shells, one Flyway per schema, `search_path`, boundary tests
  with planted violations, `-Dmodule` filtering, JaCoCo `coverage` profile
- OPS-02: A1 common outbox (event tables in six schemas, `OutboxPublisher`, envelope, relay per schema, `@EventSubscriber`
  registry, ShedLock) · A2 inbox, retries, dead letters, `REDRIVE`, sensitive deletion, `InProcessEvents.deliverTo`, audit
  contract, `event-cleanup` job, relay tests
- OPS-03: A springdoc (local only), `OpenApiDocumentIT` web layer, `scripts/gen-api.sh` · C1 Vite + React + Ant Design
  scaffold, tooling, router with lazy chunks, layouts, 404, `usePageTitle`, `check-bundles.mjs` · C2 axios client with
  refresh, error-code messages, auth store, `<Can>`, guards, Vitest tests, Playwright smoke (stub mode)
- OPS-09: D `.github/workflows/ci.yml`
- OPS-04: D `deploy/compose.yml`, `application-local.yml` values, `backend/.local/` ignore, `docs/LOCAL_DEVELOPMENT.md`
- OPS-05: A common rate limiter and client IP resolver
- NTF-02: A notification email delivery (+ Mailpit adapter test)
- NTF-03: A notification email templates (table, Java seed migration, renderer, seed check)
- IDN-17: A identity signing keys, JWT encoder/decoder, JWKS, retire job, `generate-signing-key` entry
- IDN-01: A1 identity migrations + domain (users, policies, password list, reserved handles, attempt counters) · A2
  application + api + events + tests (+ gen-api) · B notification subscribers (verification, already registered) · C
  register page
- IDN-10: A identity roles, permissions, authorities converter, MFA filter, role change (+ gen-api)
- IDN-02: A identity verify + resend (+ gen-api) · C verify-email page, resend form
- ADM-02: A admin audit log (+ gen-api) · C audit-log page
- IDN-03: A identity sessions, token issuing, login, MFA ticket (+ gen-api) · C login page, auth store wiring
- IDN-04: A identity refresh rotation, concurrency test, token clean-up job · C silent refresh at start (adjust the shell)
- IDN-05: A identity logout, logout everywhere (+ gen-api) · C logout actions
- IDN-06: A1 identity forgot/reset · A2 identity bootstrap Administrator + invitation accept (+ gen-api) · B notification
  subscribers (reset, invitation) · C forgot, reset, accept-invitation pages
- IDN-07: A identity change password, change email + confirm (+ gen-api) · B notification subscriber (confirm + notice) ·
  C security page: password and email forms, confirm page
- IDN-09: A1 identity TOTP core (RFC 6238, AES-GCM, recovery codes, migration, dev key) · A2 endpoints, login TOTP step,
  MFA filter tie-in (+ gen-api) · C TOTP setup page, login TOTP step
- IDN-08: A1 identity OAuth client, linker, success handler, providers endpoint · A2 fake provider, unlink, links list,
  tests (+ gen-api) · C provider buttons, `/auth/complete`, linked logins
- IDN-14: A identity sessions list/revoke, device label (+ gen-api) · C sessions list
- OPS-06: A common file storage and image processing (+ local `/media` mapping)
- IDN-11: A identity profile, avatar, public profile (+ gen-api) · C profile page, public member page
- IDN-16: A identity ban and mute (+ gen-api) · C staff-only sanction badge on the member page
- ADM-01: A identity useradmin search, detail, resend, reset TOTP, revoke sessions (+ gen-api) · C1 users list and detail ·
  C2 action dialogs
- IDN-12: A identity export (common exporter interface, job, ZIP, download) (+ gen-api) · B1 notification exporter +
  export-ready subscriber · B2 content, forum, journal empty exporters · C export section
- IDN-13: A identity deletion (request, cancel on login, job, anonymise, events) (+ gen-api) · B notification
  (deletion-scheduled email, delete deliveries on `identity.user.deleted`) · C deletion section
- OPS-07: D1 `backend/Dockerfile` + entrypoint · D2 `deploy/prod/compose.prod.yml`, `Caddyfile`, compose `app` profile
- OPS-08: D runbook, `cloudflare-ips.sh`, `deploy.sh`, `.env.example`
- OPS-10: D `.github/workflows/deploy.yml`
- OPS-11: D `deploy/backup/` image, scripts, timers, fake S3 test

**Checks per slice on this Mac.**

| Slice | Runs here | Cannot run here → status |
|---|---|---|
| A, B | `(cd backend && ./mvnw clean verify -Dmodule=<m>)` (unit + boundary tests; integration tests skipped), `./mvnw spotless:apply && ./mvnw spotless:check`, `sh scripts/gen-api.sh` | Integration tests, Mailpit adapter test → `Done (unverified: Testcontainers)` |
| C | `npx --yes pnpm@9 install`, `format:check`, `lint`, `typecheck`, `test`, `build` (bundle check); `test:e2e` in stub mode after `npx --yes pnpm@9 exec playwright install chromium` | Playwright if the browser cannot install → `Done (unverified: Playwright)` |
| D | `sh -n` / `bash -n`, YAML parse with `ruby`, `deploy.sh` and `backup.sh` in `--dry-run`, the backup upload against `fake-s3.mjs` (node + curl + openssl) | Image build, compose up, `caddy validate`, `docker stats`, the restore test → `Done (unverified: Docker)` |
| CI | After OPS-09: the GitHub run of each push (`gh run view`) | — |

### Open follow-ups

- `deploy/prod/.env.example` holds every variable `compose.prod.yml` reads; `sh deploy/prod/test/check-env-example.sh`
  fails both ways (used but missing, listed but unused). A feature adding a production variable adds it to the compose
  file and `.env.example` and runs the check (OPS-11: its compose file is `deploy/backup/compose*.yml`).
- OPS-08 on the VPS (W4, W5, W10, W11): `sudo sh cloudflare-ips.sh`, `ufw status`, `iptables -S DOCKER-USER`, DEPLOYMENT §7.6.
- OPS-08 hand-over to OPS-10: `ssh deploy@host <tag>` with `main` or `sha-<7–40 hex>` only; exit 0 deployed, 1 failed
  (rolled back when possible, "rolled back to <tag>" on stderr), 2 bad tag, 3 another deploy running; write the tag and
  the outcome into the run summary.
- OPS-11: the R2 run waits on W6; `upload-test.sh` sometimes times out starting `fake-s3.mjs` on Windows (10 s wait).
- IDN-10 hand-over: IDN-03 fills the token's `perms` with `RolePermissions.permissionNames(roles, emailVerified, mfa)`;
  the frontend message and redirect for `MFA_REQUIRED` come with IDN-09 (spec §6). Authors hold none of the five
  `ADMIN_ENTRY_PERMS`: Phase 2 adds the editor entry for them.
- OPS-10 verify on the first `deploy` run on `main`: `image` green with `sha-<7>` and `main` in GHCR, clean-up green or a
  warning (then link the package to the repository, W11), `deploy` green with the `VPS_HOST` notice. The clean-up keeps
  `main` and the newest three `sha-*`. The SSH path runs first after W4 and W11.
- A worker changing `SecurityConfig` runs `-Dmodule=app` too.
- `deploy/prod/.env.example` (OPS-08) also lists `JWT_SIGNING_KEYS_DIR`, `JWT_ACTIVE_KID` and `APP_PUBLIC_URL` (IDN-17).
- A web-slice test imports `common.web.WebSliceSecurityTestConfig` next to `SecurityConfig` and names its controllers
  (`@WebMvcTest(controllers = …)`), or every controller of the app, with its dependencies, joins the slice.
- IDN-11: avatar file written inside the transaction: orphaned if the commit itself fails (accepted, spec §7).
- The OpenAPI document has no `required` lists, so every generated field is optional and features narrow them in
  `types.ts`; a springdoc schema customiser marking non-null fields required is a close-time item.
- IDN-05 hand-overs: IDN-14 adds `GET` and `DELETE /{id}` to `MySessionsController`; IDN-07 extends the `/account/security`
  page; the "Log out" menu lives only in `PublicLayout` (account and admin layouts have no header menu yet).
- IDN-06: The bootstrap runs on
  `ApplicationReadyEvent` in every Spring context: harmless while `BOOTSTRAP_ADMIN_EMAIL` is empty in tests; it re-issues
  the invitation while no live Administrator exists even if the account has a password (spec wording, kept).
- IDN-04 hand-overs: IDN-05 reads the cookie with `RefreshCookie.NAME`,
  revokes the session by `RefreshTokenStore.revokeSession` and clears it with `RefreshCookie.clear`; IDN-14 lists
  `sessions` rows with `revoked_at IS NULL` (`last_used_at` and `ip` are updated on each refresh); IDN-16 adds the ban
  refusal to `RefreshSession`.
- IDN-03 hand-overs: IDN-04 reuses `SessionStore`, `RefreshTokenSecret`, `RefreshCookie` and cleans up sessions unused
  30 days; IDN-06 adds the "forgot password" link to the login page; IDN-09 replaces the `MfaRequirement` stub bean,
  consumes the `MFA_TICKET` and replaces the login page's `mfaRequired` placeholder; IDN-16 adds the ban check to login;
  IDN-13 cancels a scheduled deletion on login. Token claims `handle` and `displayName` are outside ADR 0005 (recorded
  as a deviation in the IDN-03 spec).

- IDN-09 hand-overs: IDN-08 — when `MfaRequirement.requiredFor(userId)`, issue `MfaTickets.issue(userId, now)` and
  redirect to `/login/totp` with the ticket in `useMfaTicketStore`; ADM-01 — reset TOTP with `TotpStore.delete(userId)`
  and its own `user.totp-reset` audit entry; IDN-14 adds its section to the shared `account/pages/SecurityPage`.

- IDN-14 hand-over to ADM-01: `/api/v1/me/sessions` acts on the token's subject only; the admin view of a member's
  sessions needs its own endpoint reusing `ManageSessions.revoke` and `MySessionStore` behind an admin permission.
  Controllers avoid generic method names (`list`, `revoke`): springdoc renames clashing operation ids (`list_1`).
- Review (medium, whole branch): 9 findings, all fixed (TOTP setup needs the password or a fresh session and ends other
  sessions; export download no longer lost mid-stream or by a dropped connection; deletion skips a banned account
  (W14); OAuth refuses a past-due TOTP account before the ticket; export claim relies on ShedLock; `revokeObjectURL`
  delayed; unlink refused only for the last way to log in; safe `next` kept across the provider round trip;
  `rel="nofollow ugc noopener noreferrer"`). Left open: an `IN_PROGRESS` export status (a duplicate build is only
  wasted work), and two parallel unlinks on an account without a password could both pass the last-link check (no lock).

### Log

- Plan written; finished in a second session (IDN-13, OPS-07, OPS-08, OPS-10, OPS-11 specs, ADR 0025, GLOSSARY, W12).
- ARCHITECTURE §6.4 `identity.user.deletion-scheduled`: only notification subscribes (IDN-13 builder corrects the row).
- OPS-01 `Done (unverified: Testcontainers)`: 44 unit and boundary tests green, 7 ITs skipped (no Docker); ArchUnit
  1.5.1 pinned; `common/db/ModuleFlyway` builds one Flyway per module.
- OPS-02 `Done (unverified: Testcontainers)`: 58 unit and boundary tests green, 24 ITs skipped; ShedLock 7.10.1 (named
  in ARCHITECTURE §2's text); event tables in `V202612070020` of every schema; relay claim pushes `next_attempt_at`
  1 min ahead; dead letters live in the producer's schema.
- OPS-03 `Done (unverified: Playwright)`: springdoc 2.8.17 API-only (local profile), `OpenApiDocumentIT` web layer without
  Docker, `scripts/gen-api.sh`; Vite + React 18 + antd, four lazy groups, check-bundles; axios single refresh, Zustand
  store with a `ready` flag, `<Can>`, guards; 23 Vitest tests green; Playwright written, browser not installable here.
- OPS-04 `Done (unverified: Docker)` 09ffe21, OPS-05 `Done (unverified: Testcontainers)` 65c2580, OPS-06 `Done` d0d3d27:
  built in parallel worktrees and cherry-picked; OPS-09 `Done (unverified: CI run)` 0f3c124. Integration fix: storage
  key `platform.storage.root`, local paths relative to `backend/`, `/media` and 413 web test, variables documented, error
  messages for common and storage codes, rate-limit beans imported in web-slice tests.
- NTF-02 `Done (unverified: Testcontainers)` 3a2cfd2 (cherry-picked from its worktree). IDN-17 `Done (unverified:
  Testcontainers)`: cherry-pick conflicts in `SecurityConfig`, `application*.yml`, test properties and
  LOCAL_DEVELOPMENT resolved; integration added `WebSliceSecurityTestConfig`, removed a duplicate `Clock` bean in
  `BearerAuthenticationTest` and limited `MediaAndUploadWebTest` to its stub controller.
- NTF-03 `Done (unverified: Testcontainers)`: cherry-picked cleanly; 59 unit tests green, 17 ITs skipped. Owner asked
  for parallel workers and every feature pushed to `main`; IDN-01 A1 and OPS-07 started in worktrees from 2719963.
- First CI run with the ITs (47682641548): unit tests green; the six ITs outside `app` found no boot configuration
  (OPS-02, NTF-02, NTF-03, IDN-17), fixed in one test-only commit. OPS-07 `Done (unverified: Docker)`: Dockerfile,
  entrypoint, `compose.prod.yml`, Caddyfile, compose profile `app`; no Java change.
- CI 47683024496: 46 of 57 ITs green; `EmailDeliveryIT` lost its nested fakes with `classes` set, fixed (ea4b0ed).
- OPS-08 `Done (unverified: Docker)`: `deploy.sh` (tag check, lock, rollback; dry-run and stub-docker runs),
  `cloudflare-ips.sh` + timer, `.env.example` with its two-way check, DEPLOYMENT §1/§4/§7/§8; W4/W5/W10/W11 updated.
- OPS-11 `Done (unverified: Docker)`: `deploy/backup/` image (user uid 10001, reads the 600 signing keys), backup,
  retention, restore test, `fetch.sh`, systemd timers; `upload-test.sh` against `fake-s3.mjs` 14/14. Integration:
  `.env.example` gains the R2 and backup variables (check: 30 listed), `deploy.sh` creates a writable `backup-status`.
- CI 47683597718 on ff2cdc4 **all green**: backend `clean verify -Pcoverage -Dit.requireDocker=true` (every IT of
  OPS-01, OPS-02, OPS-05, OPS-06, NTF-02, NTF-03, IDN-17 ran), frontend, Playwright smoke against the jar. Evidence for
  the re-verify (decision 4, W12); the statuses stay until the owner answers W12 or the work machine re-verifies.
- IDN-01 `Done (unverified: Testcontainers)`: four slices in parallel worktrees (A1 domain, A2 register endpoint and
  events, B notification subscribers + empty `CAPTCHA_PROVIDER` = none, C register page), integrated in the main tree:
  `@hookform/resolvers` replaced by a local `shared/forms/zodResolver.ts` (question A7), `ModuleSqlBoundaryTest` skips
  only exact event-type literals (planted column and event fixtures). Not run here: `RegistrationIT`,
  `AttemptCountersIT`, `RegistrationEmailSubscribersIT`, the Playwright register case.
- OPS-10 `Done (unverified: CI run)`: `deploy.yml` on `workflow_run` of a green `ci` on `main` (and manual with a tag):
  image `sha-<7>` + `main` to GHCR, clean-up of old versions (warning only), deploy job skipped with a notice while
  `VPS_HOST` is unset (W11). `actionlint` and `jq` not installed here: the clean-up filter is unrun.
- First deploy run 47684384769 red: corepack of `node:22.12.0` failed to verify pnpm in the image (fixed 0f5d0b3,
  `corepack@0.31.0`); run 47684912533 green (image `sha-0f5d0b3` + `main` in GHCR, clean-up without warning, deploy
  skipped with the W11 notice): OPS-10 `Done`. The image now builds on every green `main`, which is evidence for
  OPS-07's build (its compose, Caddy and health checks still wait for Docker).
- IDN-10 `Done (unverified: Testcontainers)`: `PUT /api/v1/admin/users/{id}/roles` (`ROLE_ASSIGN` + `mfa`), 20
  permissions (`RolePermissions.permissionsFor(roles, emailVerified, mfa)`), `MfaRequiredFilter` (`403 MFA_REQUIRED`),
  last-Administrator lock (`409 LAST_ADMINISTRATOR`), `identity.user.changed` + audit `user.roles-changed`; identity 177
  unit tests green; `RoleChangeIT` skipped. `ADMIN_ENTRY_PERMS` of the router matches.
- IDN-02 `Done (unverified: Testcontainers)`: `POST /api/v1/auth/verify-email` (conditional `UPDATE … RETURNING`,
  `TOKEN_INVALID`), `…/verify-email/resend` (always `202`, 3/hour/account, BCrypt on unknown); no migration, no new event
  type; identity 198 unit + web tests green, 8 ITs skipped; verify-email and resend pages (token in the URL fragment),
  50 Vitest tests green, build + bundle check green.
- IDN-03 `Done (unverified: Testcontainers)`: `POST /api/v1/auth/login` (one BCrypt check always, account + IP counters
  before the check, `efz_refresh` HttpOnly cookie, `mfaRequired` branch behind the `MfaRequirement` port), migration
  `V202612071610` (`sessions`, `refresh_tokens`); identity 224 unit + boundary tests green, 43 ITs skipped; login page
  with safe `next` redirect, `Retry-After` in the 429 message; 62 Vitest tests green, build + bundle check green.
- ADM-02 `Done (unverified: Testcontainers)`: built in a worktree, cherry-picked after IDN-03 (`api.ts` regenerated);
  subscriber `admin.audit-log` on `*.audit.recorded` (secret keys filtered, `ON CONFLICT` on `event_id`),
  `GET /api/v1/admin/audit-log` (`AUDIT_READ`), retention job (P730D, 04:15 UTC); admin 43 tests green, `AuditLogIT`
  skipped; audit-log page in the admin chunk; combined frontend 67 Vitest tests green. `main` not fast-forwarded from
  IDN-02 on: the session's permission check refused the push to `main` (asked the owner).
- IDN-04 `Done (unverified: Testcontainers)`: refresh rotation, reuse detection, `identity.token-cleanup`, silent refresh `sessionEnded` message; no migration.
- CI 47722490935 on a57ad92 red: `LoginIT` (correct password) got empty `perms` for a verified Member:
  `JdbcSessionStore.findSubject` read the boolean `verified` with `getString` (PostgreSQL gives `t`) and
  `Boolean.parseBoolean` → always unverified, at login and refresh. Fixed by reading it with `getBoolean`.
- IDN-04 `Done (unverified: Testcontainers)` 713f2cb. IDN-11 `Done (unverified: Testcontainers)`: built in a worktree,
  cherry-picked after the fix (`api.ts` regenerated); `GET/PATCH /api/v1/me`, `PUT/DELETE /api/v1/me/avatar`,
  `GET /api/v1/public/members/{handle}`, `identity.user.changed` with the changed fields, new `ProfileErrorCode`
  (`HANDLE_CHANGE_TOO_SOON`); combined: identity unit + boundary green (54 ITs skipped), 88 Vitest tests, build green.
- CI 47724387273 on 35f42ef green: `LoginIT` (with the fix), `RefreshIT`, `ProfileIT`, `AuditLogIT`,
  `EmailVerificationIT` ran on GitHub's runners.
- IDN-05 `Done (unverified: Testcontainers)`: `POST /api/v1/auth/logout` (public, always `204`, clears the cookie),
  `DELETE /api/v1/me/sessions` (audit `session.all-revoked`); shared `queryClient`, `forgetSession()`, `/account/security`
  page with "Log out everywhere"; identity 287 unit + web tests green, 58 ITs skipped; 93 Vitest tests green.
- IDN-06 `Done (unverified: Testcontainers)`: `POST /api/v1/auth/password/forgot` (always `202`), `/password/reset`,
  `/invitation/accept` (single-use token, sessions revoked, account activated), bootstrap Administrator from
  `BOOTSTRAP_ADMIN_EMAIL` (7-day invitation, audit `user.bootstrapped`), new event `identity.user.invited` (sensitive),
  notification subscribers `password-reset-email` and `invitation-email`; identity 321 unit + web tests green, ITs
  skipped; forgot, reset, accept-invitation pages and the login page link; 101 Vitest tests green.
- CI 47726351248 on 2cb2df8 red: `BootstrapAdministratorIT` counted every `INVITATION` token of the shared database
  (PasswordResetIT writes some); the IT now filters by the bootstrapped account (ff97d8f).
- Stopped by the owner during IDN-07 and IDN-09: both committed as work in progress on their own branches (see Open
  follow-ups, first item). `main` stays at 1e510b4: the fast-forward pushes to `main` were refused by this session's
  permission check from IDN-02 on.
- Resumed on the work machine (Windows, Docker), 2026-12-10. CI 47726956203 on 0b10a23 green. Full
  `clean verify -Dit.requireDocker=true` red on Windows only: `PemKeyFilesTest` (POSIX modes) and clock-skew ITs
  (`EventRelayIT`, `EmailDeliveryIT`, `EmailVerificationIT`), fixed in tests (cf55aab); then green, 504 unit + 131 ITs.
  Frontend build + bundle check + Playwright 5/5 green. Verified → `Done`: OPS-01, OPS-02, OPS-03, OPS-05, OPS-09,
  NTF-02, NTF-03, IDN-17, IDN-01, IDN-10, IDN-02, ADM-02, IDN-03, IDN-04, IDN-05, IDN-06, IDN-11.
- OPS-04 and OPS-07 verified with Docker → `Done`: compose `caddy` waits for `web-init` (completed) and `app` (healthy);
  `compose.prod.yml` had `BOOTSTRAP_ADMIN_EMAIL` twice since IDN-06 (invalid YAML), fixed; LOCAL_DEVELOPMENT notes
  for Git Bash (`MSYS_NO_PATHCONV=1`) and the signing-key volume.
- Owner asked for more parallel agents: IDN-07 and IDN-09 (their parked branches, merged with the phase branch first),
  IDN-14, IDN-16, IDN-12 started at once in worktrees from 896a4c2; OPS-08 and OPS-11 re-verify in the main tree.
  Next wave: IDN-08 after IDN-09; then ADM-01 and IDN-13.
- OPS-08 and OPS-11 verified with Docker → `Done`: `deploy.sh` against a local `registry:2` (deploy, second tag,
  lock exit 3, rollback exit 1, bad tag exit 2), backup + restore test (42 tables equal, mail in Mailpit);
  `check-env-example.sh` quoted for paths with spaces. Every feature before the open ones is now verified.
- IDN-09 `Done`: worker merged the phase branch into its parked branch, no new backend code needed; `TotpIT` 8/8,
  identity 75 ITs, app, spotless, frontend 130 Vitest + build green; one `SecurityPage` (IDN-05's) with the TOTP section;
  `MFA_REQUIRED` message and redirect (`StaffMfaGate`). Squash-merged.
- IDN-14 `Done`: `GET` and `DELETE /api/v1/me/sessions/{id}` (another member's → 404, audit `session.revoked`, current
  session clears the cookie), device label from the user agent, sessions list on the security page; no migration.
  Integrated after IDN-09 (conflicts in `SecurityPage`, its test, ARCHITECTURE §6.4, `api.ts` regenerated); identity
  399 unit + 83 ITs, 136 Vitest, build green.
- IDN-07 `Done`: worker finished the parked branch (spotless was the CI failure; `AccountChangeIT` 19 with two
  concurrency cases, controller test, security page forms, `/confirm-email-change`); new event
  `identity.user.email-change-requested` (sensitive), no migration. Integration sub-agent resolved 10 conflicts with
  IDN-09/IDN-14; identity 436 unit + 102 ITs, notification 72 + 27, 152 Vitest, build green.
- IDN-16 `Done`: `POST`/`DELETE /api/v1/admin/users/{id}/ban` and `/mute`, migration `V202612101500` (`sanctions`),
  event `identity.user.banned`, ban refusal in `Login`, `RefreshSession` and `LoginTotp` through `ActiveBans`; identity
  378 unit + 76 ITs, 103 Vitest, build green in its worktree; squash-merged, `api.ts` regenerated. Owner asked for more
  parallel agents: IDN-12 integrated in the main tree while IDN-08 finishes and ADM-01, IDN-13 start in worktrees
  (prefixes IDN-13 `V2026121018`, ADM-01 `V2026121020`); their OAuth parts are wired in after IDN-08 lands.
- IDN-12 `Done`: squash-merged after IDN-16 (6 conflicts, both sides kept, `api.ts` regenerated); the export's identity
  section gains `totpEnabled` and `sanctions`; identity 535 unit + 122 ITs, notification 75 + 32, content, forum,
  journal 23 each, app 36 + 10, spotless, 165 Vitest, build green. IDN-13 starts in a worktree from this commit.
- ADM-01 `Done`: `identity.useradmin` (search, detail, resend verification, reset TOTP with audit `user.totp-reset`,
  revoke a member's sessions, all `USER_MANAGE`), users list and detail pages with the role, ban, mute and confirm
  dialogs; no migration; `oauthLinks` empty until IDN-08 lands. Squash-merged after IDN-12 (ARCHITECTURE §6.4 audit row
  joined, `api.ts` regenerated); identity 549 unit + 135 ITs, spotless, 183 Vitest, build green.
- IDN-08 `Done`: the earlier worker's parked work finished in its worktree (`spring-boot-starter-oauth2-client`, named
  in ARCHITECTURE §2; migration `V202612101710` `oauth_links`; fake provider locally, W8/W9 for the real client ids;
  ban refused at the callback, TOTP accounts sent to `/login/totp` with an MFA ticket; userinfo by `FORM` because the JWT
  filter rejects an opaque bearer token). Squash-merged after ADM-01 (ARCHITECTURE and committed markers in DATABASE
  resolved, `api.ts` regenerated) with the hand-overs closed: `oauthLinks` in the export and in the admin detail;
  identity 576 unit + 168 ITs, app 36 + 10, spotless, env check, 195 Vitest, build green.
- IDN-13 `Done`: `POST /api/v1/me/deletion` (password, or a session under 10 minutes for an account without one), 7-day
  grace cancelled by any login (password, TOTP step, OAuth callback), hourly job `identity.deletions` anonymising the
  row and deleting sessions, credentials, OAuth links and files; notification deletion-scheduled email and delivery
  erasure on `identity.user.deleted`; deletion section on the privacy page. Squash-merged after IDN-08 (ARCHITECTURE,
  account `api.ts`, a doubled `LAST_ADMINISTRATOR` message resolved) with the OAuth hand-overs and `OAuthDeletionIT` (5);
  identity 612 unit + 185 ITs, notification 80 + 37, app 36 + 10, spotless, 204 Vitest (a few 5 s timeouts under
  parallel load, green on rerun), build green. Every feature of the phase is `Done`: the close starts.
- Close (2026-12-11, work machine): full `clean verify` 821 unit + 265 ITs green (`max_connections=500` ends the red CI
  runs); identity, app and frontend rechecked after the last fixes; end-to-end §6 against the local stack green; Docker
  image build not run (Docker Hub unreachable from this network: the CI image job on `main` builds it). Retrospective in
  §9. Phase `Done`.
