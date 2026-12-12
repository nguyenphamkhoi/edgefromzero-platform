# 0030. One-click unsubscribe tokens travel in the URL path and are not single-use

- Status: Accepted
- Date: 2026-12-11
- Feature: NTF-04, NTF-05, NTF-06, NTF-07 (Phase 2 plan decision 9)

## Context

Every notification email, digest and newsletter issue needs a one-click unsubscribe link that works without a login
(NTF-04, NTF-07) and the `List-Unsubscribe` and `List-Unsubscribe-Post` headers (ADR 0011 point 5). Mail clients act on
those headers themselves: RFC 8058 has them send `POST <url>` with the body `List-Unsubscribe=One-Click`, without running
any page, so the secret must be part of the URL. ADR 0026 puts every single-use token in the URL fragment, which a server
never receives, so it cannot apply to this link.

| Option | Why not chosen |
|---|---|
| A token in the fragment, as ADR 0026 | The header's POST never carries the fragment; one-click unsubscribe from the mail client would not work |
| A signed token (HMAC of member and type) with no table | Needs a signing secret in the environment, one more secret to create, keep and rotate |
| No header, a link to a logged-in settings page | Fails "no login needed" and the bulk-sender rules of the large mail providers |

## Decision

1. An **unsubscribe token** is 256 random bits; only its SHA-256 hash is stored, with its scope: one Member and one
   notification type (or the digest), or one newsletter subscriber. It has no expiry and is not consumed. Amended
   2026-12-11 (Phase 2 plan decision 41): a stored hash cannot be turned back into a link, and the raw token must not be
   stored either, also not in a queued delivery's variables; so the email sender issues a **fresh token for every email
   when it sends it** (a short transaction writes the hash with the scope the delivery names, before the SMTP call). The
   raw token exists only in that email; every earlier token of the same scope keeps working.
2. The `List-Unsubscribe` header carries `<APP_PUBLIC_URL>/api/v1/public/unsubscribe/<token>` (and `mailto:` is not
   offered); a `POST` there with `List-Unsubscribe=One-Click` unsubscribes at once and answers `200` whatever the token
   (an unknown token changes nothing). The link in the email body is `<APP_PUBLIC_URL>/unsubscribe#token=<token>`: the SPA
   page shows what will stop and POSTs the token to the same endpoint, so the body link keeps the fragment rule.
3. The token can only turn off what its scope names (set the type's channel to off, or the subscriber to
   `UNSUBSCRIBED`); it never logs in, never reads data and never turns anything on. Unsubscribing is idempotent.
4. Request logs and the request-id filter never log the path of `/api/v1/public/unsubscribe/**` beyond its prefix.

## Consequences

- One-click unsubscribe works in every mail client, with no new secret.
- The token reaches Caddy's and the app's access path, an accepted exception to ADR 0026 because all it can do is stop
  emails; a leaked token at worst unsubscribes its owner.
- An Account deletion deletes the Member's tokens; an unsubscribed newsletter subscriber keeps its tokens, so the link of
  an old issue still answers.
- One token row per sent email: the table grows with the mail volume, bounded by the daily mail cap (about
  `MAIL_DAILY_LIMIT` rows a day, plus retries). A failed send leaves a token nobody holds, which is harmless.
