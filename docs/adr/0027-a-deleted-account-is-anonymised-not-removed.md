# 0027. A deleted account is anonymised, not removed

- Status: Accepted
- Date: 2026-12-10
- Feature: IDN-13 (plan decisions 22 to 24, 39, 40)

## Context

Other modules keep plain `UUID` references to an account without a foreign key (B1): forum posts, audit entries, journal
rows. A deleted account must disappear as a person, free its email and handle, and leave those ids valid.

## Decision

After a request and a 7-day grace period (any completed login cancels it), the hourly job `identity.deletions` anonymises
the `identity.users` row in one transaction: `email`, `handle`, `bio`, `website_url`, `avatar_key` become null,
`display_name` becomes `Deleted member`, `status` becomes `DELETED`. Its sessions, credentials, TOTP factor, recovery
codes, OAuth links, tokens, sanctions and export files are deleted, and `identity.user.deleted` is published for the other
modules' subscribers, each idempotent. The unique indexes on email and handle are partial (`status <> 'DELETED'`), so the
address can register again. Audit entries stay until their two-year retention. A member who requested deletion and is then
banned is skipped until the ban ends (WAITING_ON_USER W14). A login after the grace ended but before the job ran is refused
like a deleted account.

## Consequences

- Ids stored elsewhere never dangle; each later module adds its own `identity.user.deleted` subscriber and exporter data to
  its definition of done.
- Re-registration with the same email is a new account with no history.
- The job and a role change on the same Administrator can deadlock; PostgreSQL aborts one side and the job retries at its
  next run (open item: one lock order).
