# 0026. Single-use link tokens travel in the URL fragment

- Status: Accepted
- Date: 2026-12-10
- Feature: IDN-02, IDN-06, IDN-07, IDN-12 (plan decision 21)

## Context

Emails carry single-use links (verify an address, reset a password, accept an invitation, confirm an email change,
download a data export). A token in the query string (`?token=…`) reaches the web server's access log, a reverse proxy
log and, through the `Referer` header, any outside resource the page loads. Caddy and the app log request lines.

## Decision

The token sits in the URL fragment (`/verify-email#token=<raw>`). The browser never sends the fragment to a server. The
SPA page reads it and POSTs it in the request body (`POST /api/v1/auth/verify-email`, `/api/v1/auth/password/reset`,
`/api/v1/auth/invitation/accept`, `/api/v1/auth/email-change/confirm`, the export download). The server stores only the
SHA-256 hash and consumes it with one conditional `UPDATE`. An event carrying such a link is sensitive (ADR 0025).

## Consequences

- No token in any server log or `Referer`; a link works only in a browser that runs the SPA.
- Every new single-use link follows the same shape: a page that reads the fragment, a POST that consumes the token.
- A link opened with JavaScript disabled does nothing: accepted, the whole product needs the SPA.
