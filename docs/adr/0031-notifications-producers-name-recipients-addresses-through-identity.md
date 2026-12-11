# 0031. Notifications: the producing module names the recipients; notification reads their addresses through identity

- Status: Accepted
- Date: 2026-12-11
- Feature: NTF-01, NTF-04, NTF-05, FRM-05, FRM-07, FRM-10, FRM-12 (Phase 2 plan decisions 7 and 8)

## Context

Phase 2 adds notifications that are not Account emails: a reply in a watched thread, a mention, an accepted answer, a
report outcome, the moderation queue, digests and newsletter issues. Two questions follow. Who decides which Members are
told: the module that knows the watchers and the reporters (forum), or notification? And where does notification find
the address of an email notification? ADR 0025 puts the address into the event for Account emails, because the address
may not be stored yet (an email change); that is not the case here, and a reply's event would otherwise carry dozens of
addresses.

| Option | Why not chosen |
|---|---|
| Notification asks forum for the watchers of a thread through a facade | Notification would learn forum rules (watch levels, auto-watch, who replied, who was mentioned instead) |
| Addresses in every forum event | Forum does not own addresses; every such event would be sensitive and could never be re-driven |
| A copy of members' addresses in notification, fed by events | A second store of personal data to keep in sync and erase |

## Decision

1. The producing module puts the **recipient ids** into the payload (`recipientIds`, `mentionedUserIds`,
   `reporterIds`, `replyAuthorId`), already filtered by its own rules (not the actor, not a Muted watch level, a
   mentioned Member gets the mention instead of the reply). Payloads stay ids only, so these events are not sensitive.
2. Notification turns each recipient into a notification row by the Member's preference for the type (in-app, email,
   digest, off). Titles and links are built once, when the row is written, from facade reads (`forum.facade.ThreadDirectory`,
   `identity.facade.MemberDirectory`, `content.facade.PostDirectory`): one batched call per event.
3. For an email, notification reads the address through `identity.facade.MemberContacts` (`emailsOf(Set<UUID>)`) when
   it writes the delivery row, and stores it in `email_deliveries.to_address` as for any delivery. The facade returns
   only verified, live accounts without an active Ban; a missing address means no email.
4. Staff recipients (the moderation queue, a ban request) are named by notification from `MemberDirectory.staffWith(role)`
   because the event's producer does not know who the staff are.

## Consequences

- Forum rules stay in forum; notification stays a delivery service with preferences.
- An address is read at the time the email is queued, so an email change made a minute later is not followed; the next
  email uses the new address.
- ADR 0025 is unchanged for Account emails; the two paths meet only in `email_deliveries`.
