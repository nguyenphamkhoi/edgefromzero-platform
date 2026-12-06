# 0025. Account-email events carry the recipient's address and are sensitive

- Status: Accepted
- Date: 2026-12-06
- Feature: IDN-01, IDN-06, IDN-07, IDN-12, IDN-13, NTF-02

## Context

Identity owns the accounts; notification sends the account emails (verification, reset, "already registered", email
change, invitation, export ready, deletion scheduled) when it receives identity's events (ADR 0004, ADR 0011). The
notification module has no copy of members' addresses, so it must learn the recipient somewhere. The recipient is not
always the account's stored address: the email-change link goes to the new address before it is stored, the "already
registered" email answers an attempt with an address, and the invitation goes to an account that has no password yet.

ADR 0004 calls an event sensitive when it carries a single-use link: its outbox row is deleted after delivery and its
dead letter keeps no envelope. Several of these emails carry no link but do carry an address.

| Option | Why not chosen |
|---|---|
| Notification reads the address through an identity facade at send time | Cannot address the new email of a change (not stored yet); a synchronous call per email; the address could change between the action and the send |
| A copy of members' addresses in notification, fed by events | A second store of personal data to keep in sync and delete; still wrong for the email change |

## Decision

The address (and the display name, for the greeting) travels in the event, and every identity event whose payload holds
an email address is published as sensitive, like the events with a single-use link. This refines ADR 0004 point 4:
sensitive means "carries a single-use link or an email address".

1. Sensitive identity events of Phase 1: `identity.user.verification-requested`, `identity.user.registration-repeated`,
   `identity.user.password-reset-requested`, `identity.user.email-change-requested`, `identity.user.invited`,
   `identity.export.ready`, `identity.user.deletion-scheduled`. Their payloads hold `userId`, the address(es), the
   display name and the facts of the email (link, expiry, date); the link is built by identity from `APP_PUBLIC_URL`.
2. Events without an address stay ordinary and carry ids only: `identity.user.registered`, `identity.user.changed`,
   `identity.user.banned`, `identity.user.deleted`, `identity.audit.recorded`.
3. A sensitive event's outbox row is deleted after delivery; its dead letter has no envelope and cannot be re-driven
   (the member repeats the action: resend, forgot password, export again); its payload is never logged.
4. Notification sends these emails from the subscriber (`sendNow`, ADR 0011 point 3) and stores only the outcome with
   `to_address` and `user_id`, deleted with the account (IDN-13).
5. Catalog changes (ARCHITECTURE §6.4, each builder adds its row): new `identity.user.registration-repeated`,
   `identity.user.email-change-requested`, `identity.user.invited`; `identity.user.deletion-scheduled` is sensitive and
   only notification subscribes to it; `identity.user.registered` loses the welcome email (no feature asks for one). The
   `<module>.audit.recorded` payload contract is defined by OPS-02.

## Consequences

- Notification never calls identity to send an email, and an email goes to the address that was current when the member
  acted.
- An address stays in the producer's outbox only until delivery (about a second), and never in a dead letter.
- A failed sensitive delivery is not recoverable by an Administrator; the member retries. The admin dashboard counts
  these dead letters like any other.
- A new identity event that carries an address must use `publishSensitive`; a test per event checks the flag.
