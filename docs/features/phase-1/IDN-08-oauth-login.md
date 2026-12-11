# IDN-08 — OAuth login (Google, GitHub)

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Done |
| Depends on | IDN-03, IDN-09 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-08 |

## 1. Goal

A visitor signs in with Google or GitHub (or, locally, a fake provider); the identity is linked to an existing account by
a verified equal email or creates a new one; staff still pass TOTP.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/auth/providers` | public | — | `200 [{id: "google"\|"github"\|"fake", name}]` (configured only) | — |
| GET | `/api/v1/auth/oauth/{provider}/start` | public | — | `302` to the provider (state, PKCE) | `404 NOT_FOUND` (unconfigured) |
| GET | `/api/v1/auth/oauth/{provider}/callback` | public | `code`, `state` | `302 /auth/complete` + refresh cookie, or `302 /auth/complete#mfaTicket=…` | `302 /auth/complete?error=OAUTH_FAILED` |
| GET | `/api/v1/me/oauth-links` | authenticated | — | `200 [{provider, linkedAt}]` | — |
| DELETE | `/api/v1/me/oauth-links/{provider}` | authenticated | — | `204` | `404 NOT_FOUND`, `409 PASSWORD_REQUIRED` |
| GET, POST | `/api/v1/auth/oauth/fake/authorize`, `/token`, `/userinfo` | public, only with `OAUTH_FAKE_ENABLED=true` | as OAuth 2.0 | an HTML page listing test identities; token and user-info JSON | `404` when off |

## 3. Rules and acceptance criteria

- [x] ADR 0007: start and callback endpoints; link by verified equal email, otherwise a new account; buttons only for
      configured providers; the local fake provider completes the flow in tests and in local development; unlink needs a
      password set; staff pass TOTP after OAuth
- [x] `spring-boot-starter-oauth2-client`; authorization base URI `/api/v1/auth/oauth/{registrationId}/start`, redirect URI
      `APP_PUBLIC_URL/api/v1/auth/oauth/{registrationId}/callback`; the authorization request stored in an `HttpOnly`
      short-lived cookie (stateless app), not a server session (derived)
- [x] Providers registered only when their id is set: `OAUTH_GOOGLE_CLIENT_ID`/`_SECRET` (scopes `openid email profile`),
      `OAUTH_GITHUB_CLIENT_ID`/`_SECRET` (scopes `read:user user:email`; the email from `/user/emails`, primary and
      verified only) (derived)
- [x] `OAuthAccountLinker`: known (`provider`, `subject`) → that account; else a provider-verified email equal to a live
      account's email → link (audit `user.oauth-linked`); else a new account (MEMBER, `ACTIVE`, `email_verified_at` now,
      no credential, handle from the email's local part made valid and unique with a number, display name from the
      provider ≤ 50), `identity.user.registered`; an unverified provider email never links (derived)
- [x] Refused (banned — via IDN-16 —, `DELETED`) → `302 /auth/complete?error=OAUTH_FAILED`, same as any provider error
      (derived)
- [x] Success: account with confirmed TOTP → an MFA ticket in the fragment (IDN-09's `login/totp` finishes); otherwise the
      session starts (`SessionStarter`, IDN-03) and the SPA calls refresh (derived)
- [x] Fake provider (ADR 0007 point 3): served by the app under `/api/v1/auth/oauth/fake/*` and registered as provider
      `fake` only when `OAUTH_FAKE_ENABLED=true`; the app refuses to start with it when `APP_PUBLIC_URL` is not
      `http://localhost…`; identities: `alice@fake.test` (verified), `bob@fake.test` (verified), `eve@fake.test`
      (unverified) (derived)
- [x] Unlink: the account has no credential → `409 PASSWORD_REQUIRED`; audit `user.oauth-unlinked` (derived)
- [x] Variables in LOCAL_DEVELOPMENT.md and `.env.example`; W8, W9 exist (derived)
- [x] Tests (through the fake provider, the full redirect chain with MockMvc): new account, link by verified email, no link
      for the unverified one, known subject, staff with TOTP gets a ticket, banned → error, providers list with and without
      variables, unlink success / `PASSWORD_REQUIRED` / not found; the start-up refusal of the fake provider with a public
      URL

## 4. Data and events

Migration `V202612101710__identity_oauth_links.sql` (DATABASE §4): `oauth_links` (S): `user_id` fk, `provider` check
`google`/`github`/`fake`, `subject VARCHAR(255)`, `email_at_link VARCHAR(254)`; `oauth_links_provider_subject_uq`;
`oauth_links_user_idx`. Events: `identity.user.registered` (new account), `identity.audit.recorded`.

## 5. Security

State and PKCE by Spring Security; the MFA ticket travels in the URL fragment (never sent to a server); the fake provider
cannot run on a public URL. `email_at_link` is personal data (exported, deleted with the account).

## 6. Frontend

`auth` chunk: provider buttons on `/login` and `/register` from `GET /api/v1/public/auth/providers` (none shown when the
list is empty); `/auth/complete` (`OAuthCompletePage`): with `#mfaTicket` → `/login/totp`, with `?error` → message,
otherwise refresh then home. `account` chunk: "Linked logins" section on the security page (list, unlink, the
`PASSWORD_REQUIRED` message with a link to set a password).

## 7. Result

- Backend (`identity/oauth/{api,application,domain,infrastructure}`): `spring-boot-starter-oauth2-client` (ARCHITECTURE §2
  names it) configured through a customizer that `SecurityConfig` applies when the identity module supplies it. Registrations
  exist only for a provider whose id is set (`ConfiguredRegistrations`); the authorization request lives in a signed,
  short-lived `HttpOnly` cookie (`CookieAuthorizationRequestRepository`); `OAuthLoginHandlers` ends the callback; GitHub's
  verified primary email comes from `/user/emails` (`GithubUserService`); `OAuthAccountLinker` (known subject, then
  verified email, then new account; retried on a lost unique-constraint race) and `OAuthSignIn` (ban check through
  `ActiveBans`, then MFA ticket or `SessionStarter`); `OAuthLinks` (list, unlink with `409 PASSWORD_REQUIRED`); the fake
  provider (`FakeProvider`, `FakeProviderController`) refuses to start unless `APP_PUBLIC_URL` is `http://localhost…`.
- Migration `V202612101710__identity_oauth_links.sql`; events `identity.user.registered` (new account) and audit
  `user.oauth-linked` / `user.oauth-unlinked`; ARCHITECTURE §6.4, DATABASE, GLOSSARY, LOCAL_DEVELOPMENT, W8 and W9 updated;
  `deploy/prod/.env.example` keeps `OAUTH_GOOGLE_*` / `OAUTH_GITHUB_*` (`check-env-example.sh` green).
- Frontend: `OAuthButtons` (on `/login` and `/register`, hidden while loading, on error and with no provider),
  `OAuthCompletePage` at `/auth/complete` (fragment `#mfaTicket` into `useMfaTicketStore` then `/login/totp`, `?error`
  message, otherwise refresh then home), `LinkedLogins` on the security page (list, unlink, `PASSWORD_REQUIRED` with a link
  to the forgot-password page); `OAUTH_FAILED` and `PASSWORD_REQUIRED` messages; `api.ts` regenerated.
- Tests: unit (`HandleSuggestionTest`, `ConfiguredRegistrationsTest`, `CookieAuthorizationRequestRepositoryTest`,
  `FakeProviderTest`, `GithubEmailsTest`, `ProviderProfilesTest`); integration through the fake provider and the full
  redirect chain (`OAuthLoginIT`: new account, link by verified email, pending account, unverified email never links,
  known subject, handle clash, TOTP ticket without a session, actively banned refused with no session or ticket, expired
  ban allowed, deleted refused, no cookie, tampered state, provider error, replayed code, parallel first logins; providers
  list, start, unlink five cases including another member's provider as `404`), `OAuthGoogleIT` (providers list and start with a Google id),
  `OAuthDisabledIT` (fake endpoints `404` when off); Vitest `OAuthButtons`, `OAuthCompletePage`, `LinkedLogins`.
- Deviations: (1) The fake provider's user-info endpoint accepts `POST` with the token in the form body (client setting
  `AuthenticationMethod.FORM`): Spring sends a Bearer header otherwise, and the application's own JWT filter rejects an
  opaque Bearer token with `401` even on a public path. (2) The MFA ticket goes through `/auth/complete#mfaTicket=…` as the
  spec says; the SPA moves it into `useMfaTicketStore` and replaces the URL, so it is not kept in the history. (3) Controller
  methods are named `providers` and `listLinks`: a generic `list` renames the audit log's generated operation id.
- Follow-ups: `oauthLinks` (`provider`, `linkedAt`, `emailAtLink`) in IDN-12's `AccountData` export section (done at
  the integration, with the admin detail's `oauthLinks`); IDN-13 deletes `oauth_links` rows with the account (done: `JdbcDeletionStore.deleteAccountRows`; `OAuthSignIn` also cancels a scheduled deletion on a completed login and refuses an account past its due date); the
  provider buttons ignore `?next=` (a login through a provider always lands on the home page).
- Verified 2026-12-10 on the work machine: `(cd backend && ./mvnw -B clean verify -Dit.requireDocker=true -Dmodule=identity)` green (522 unit tests, 145 integration tests) and `-Dmodule=app` green (36 + 10); spotless check clean; `check-env-example.sh` green; frontend `format:check`, `lint`, `typecheck`, `test` (166) and `build` (bundle check) green.
- Review fix: for an account with TOTP whose deletion grace is over, `OAuthSignIn` no longer issues an MFA ticket (it checks
  `CancelDeletionOnLogin.requireNotPastDue` first and answers `OAUTH_FAILED`); test in `OAuthDeletionIT`.
- Review fix: unlink answers `409 PASSWORD_REQUIRED` only when the account has no password and this is its last linked login
  (`OAuthLinks.unlink`); with another provider linked it succeeds. Test: `OAuthLoginIT`.
- Review fix: deviation "provider buttons ignore `?next=`" is closed: `OAuthButtons` keeps the safe `next` of the login page in
  `sessionStorage` (`oauthNext.ts`, a path only) before leaving; `OAuthCompletePage` uses it after the refresh and passes it to
  `/login/totp?next=` for a ticket, then forgets it. Tests: `OAuthCompletePage.test.tsx`, `OAuthButtons.test.tsx`.