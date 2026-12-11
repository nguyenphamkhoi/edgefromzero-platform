# 0028. A ban is a sanction row, never a user status

- Status: Accepted
- Date: 2026-12-10
- Feature: IDN-16 (plan decisions 18 and 35)

## Context

The first database draft held a ban twice: `users.status = 'BANNED'` and a sanction row. Two sources can disagree, and a
temporary ban would need a job to flip the status back.

## Decision

`identity.sanctions` is the only source. A ban or mute is active while `lifted_at IS NULL` and `until` is null or in the
future (`ActiveBans`); a partial unique index allows one active sanction per user and kind. `users.status` has no
`BANNED`. A ban revokes every session in the transaction that inserts it and publishes `identity.user.banned`; login,
refresh, the TOTP step and the OAuth callback refuse with the answer of a wrong password. Nobody sanctions themselves, an
account holding ADMIN cannot be banned, a Moderator cannot mute staff.

## Consequences

- An expired ban needs no job; lifting one is an update plus an event.
- Every path that starts a session must ask `ActiveBans`; a new login path adds the check and a test.
