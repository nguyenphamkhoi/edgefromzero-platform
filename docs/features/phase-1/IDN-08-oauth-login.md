# IDN-08 — OAuth login (Google, GitHub)

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Planned |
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

- [ ] ADR 0007: start and callback endpoints; link by verified equal email, otherwise a new account; buttons only for
      configured providers; the local fake provider completes the flow in tests and in local development; unlink needs a
      password set; staff pass TOTP after OAuth
- [ ] `spring-boot-starter-oauth2-client`; authorization base URI `/api/v1/auth/oauth/{registrationId}/start`, redirect URI
      `APP_PUBLIC_URL/api/v1/auth/oauth/{registrationId}/callback`; the authorization request stored in an `HttpOnly`
      short-lived cookie (stateless app), not a server session (derived)
- [ ] Providers registered only when their id is set: `OAUTH_GOOGLE_CLIENT_ID`/`_SECRET` (scopes `openid email profile`),
      `OAUTH_GITHUB_CLIENT_ID`/`_SECRET` (scopes `read:user user:email`; the email from `/user/emails`, primary and
      verified only) (derived)
- [ ] `OAuthAccountLinker`: known (`provider`, `subject`) → that account; else a provider-verified email equal to a live
      account's email → link (audit `user.oauth-linked`); else a new account (MEMBER, `ACTIVE`, `email_verified_at` now,
      no credential, handle from the email's local part made valid and unique with a number, display name from the
      provider ≤ 50), `identity.user.registered`; an unverified provider email never links (derived)
- [ ] Refused (banned — via IDN-16 —, `DELETED`) → `302 /auth/complete?error=OAUTH_FAILED`, same as any provider error
      (derived)
- [ ] Success: account with confirmed TOTP → an MFA ticket in the fragment (IDN-09's `login/totp` finishes); otherwise the
      session starts (`SessionStarter`, IDN-03) and the SPA calls refresh (derived)
- [ ] Fake provider (ADR 0007 point 3): served by the app under `/api/v1/auth/oauth/fake/*` and registered as provider
      `fake` only when `OAUTH_FAKE_ENABLED=true`; the app refuses to start with it when `APP_PUBLIC_URL` is not
      `http://localhost…`; identities: `alice@fake.test` (verified), `bob@fake.test` (verified), `eve@fake.test`
      (unverified) (derived)
- [ ] Unlink: the account has no credential → `409 PASSWORD_REQUIRED`; audit `user.oauth-unlinked` (derived)
- [ ] Variables in LOCAL_DEVELOPMENT.md and `.env.example`; W8, W9 exist (derived)
- [ ] Tests (through the fake provider, the full redirect chain with MockMvc): new account, link by verified email, no link
      for the unverified one, known subject, staff with TOTP gets a ticket, banned → error, providers list with and without
      variables, unlink success / `PASSWORD_REQUIRED` / not found; the start-up refusal of the fake provider with a public
      URL

## 4. Data and events

Migration `V202612070320__identity_oauth_links.sql` (DATABASE §4): `oauth_links` (S): `user_id` fk, `provider` check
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

