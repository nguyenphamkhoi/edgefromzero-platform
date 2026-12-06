# 0007. OAuth login with Google and GitHub through Spring Security's OAuth2 client, with a local fake provider

- Status: Accepted
- Date: 2026-12-06
- Feature: IDN-08

## Context

Members should be able to sign in with Google or GitHub. Both need OAuth client ids and secrets registered by the owner
(an account and a secret: `WAITING_ON_USER.md`). The phases must build and test the flow without them.

| Option | Why not chosen |
|---|---|
| Hand-written OAuth code | Spring Security's OAuth2 client (already part of the Spring Security stack) does state, PKCE and the code exchange correctly |
| A login-as-a-service provider | An outside account and a monthly cost |

## Decision

1. `spring-boot-starter-oauth2-client` handles `/api/v1/auth/oauth/{provider}/start` and the callback. A success handler
   in identity resolves the account through an `OAuthAccountLinker`: a known `(provider, subject)` logs that account in; a
   provider-verified email equal to an existing account's email links it; otherwise a new MEMBER account is created
   (email already verified). Then it starts a session (refresh cookie) and redirects to `/auth/complete`, where the SPA
   calls refresh. A staff account gets a one-time MFA ticket instead and passes TOTP first (ADR 0008).
2. A provider is registered only when its client id is set (`OAUTH_GOOGLE_CLIENT_ID`, `OAUTH_GITHUB_CLIENT_ID` and their
   secrets); `GET /api/v1/public/auth/providers` tells the SPA which buttons to show.
3. **Local fake provider**: with `OAUTH_FAKE_ENABLED=true` (local profile only; the app refuses to start with it when
   `APP_PUBLIC_URL` is not `localhost`), a `fake` provider whose authorization page is served by the app lets the developer
   pick a test identity. Tests use it and a stubbed token endpoint.
4. The GitHub email comes from the `/user/emails` endpoint (primary and verified only).

## Consequences

- No new library; the real providers are switched on by four environment variables.
- An account linked by email trusts the provider's verification; a provider that does not mark the email verified never
  links, it creates a separate account.
- Unlinking a provider requires a password on the account (IDN-08 acceptance), so no one locks themselves out.
