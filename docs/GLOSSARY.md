# Glossary

The ubiquitous language of the EdgeFromZero platform: one section per module (bounded context). A term used in several
modules is defined in each, and the definitions say how they differ. Phase 1 defines Identity, Notification and Admin;
Content, Forum and Journal get their sections with their phases.

## Relationships between modules

- **Identity → Notification**: every Account email is sent in answer to an Identity event that carries the recipient's
  address
- **Every module → Admin**: each sensitive action becomes an Audit entry
- **Identity → every module**: a Data export collects each module's part; an Account deletion makes each module delete
  or anonymise its part
- **Identity → Forum** (Phase 2): the forum enforces a Mute; Trust levels are computed from forum activity

## Identity

**Account**:
What a person signs in with: an email address, a password and/or Linked logins, Roles and an Account status.
_Avoid_: User, login, profile

**Member**:
A person with an Account, as the rest of the platform shows them (Display name, Handle, avatar, Trust level); Staff are
Members too.
_Avoid_: User, customer, subscriber

**Guest**:
A visitor who is not logged in.
_Avoid_: Anonymous user, visitor

**Handle**:
A Member's unique public name (3–20 lower-case letters, digits or underscores), used in profile addresses and mentions;
changeable once per 30 days (the old Handle is free at once, with no redirect). A Member's profile is shown by Handle at
`/members/<handle>`; its bio is plain text.
_Avoid_: Username, nickname, slug

**Reserved handle**:
A Handle nobody may take (`admin`, `api`, `me`, `login` …) because it would collide with a route, a system name or
impersonate Staff; the list is in code.
_Avoid_: Blocked name, banned username

**Common password**:
A password found in the shipped list of the 10 000 most used passwords; refused at registration and whenever a password is
set, compared in lower case.
_Avoid_: Weak password (too broad), blacklisted password

**Display name**:
The name shown next to a Member's content; free text, not unique.
_Avoid_: Full name, real name

**Account status**:
Where an Account stands: Pending verification (may log in, may not post or use the journal), Active, Deletion scheduled,
Deleted. A Ban is not a status; it is a Sanction.
_Avoid_: State "banned", "disabled"

**Email verification**:
Proof that the Member owns the address, given by opening a Single-use link.
_Avoid_: Activation, confirmation

**Single-use link**:
A link with a random secret emailed to a Member, valid once and for a limited time (verification, password reset, email
change, Invitation, Data export download).
_Avoid_: Magic link, token URL

**Honeypot**:
A form field hidden from people that only bots fill; a filled one is answered as a success and nothing is stored or sent.
_Avoid_: Trap field

**Role**:
One of Member, Author, Moderator, Administrator; every Account holds Member, and any of the others can be added.
_Avoid_: Group, rank

**Staff**:
Accounts holding Author, Moderator or Administrator; they must use Two-factor authentication.
_Avoid_: Admins (for all Staff), team

**Administrator**:
The Role that runs the site: Members and their Roles, Bans, settings, the Audit log. There is always at least one.
_Avoid_: Superuser, owner, root

**Permission**:
One named thing an Account may do (assign roles, ban a Member, read the Audit log); Roles grant Permissions, and the
platform checks Permissions, never Roles.
_Avoid_: Right, privilege, scope

**Staff permission**:
A Permission that is not Member-level (everything except taking part in the forum and using the journal). It is in an
access token only after the second factor passed; Member-level Permissions need a verified email.
_Avoid_: Admin right

**Last Administrator**:
The only live Account holding the Administrator Role; its Role cannot be removed.
_Avoid_: Sole admin

**Bootstrap Administrator**:
The first Administrator, created at start-up from a configured email address and sent an Invitation.
_Avoid_: Root account, seed admin

**Invitation**:
An email with a Single-use link (7 days) to set the password of an Account created for someone.
_Avoid_: Welcome email, sign-up link

**Trust level**:
A Member's standing in the forum, 0 to 3, computed from their activity; higher levels unlock forum abilities (Phase 2).
_Avoid_: Rank, karma, reputation

**Sanction**:
A Staff measure against a Member, a Ban or a Mute, active until its end (if any) or until it is lifted.
_Avoid_: Penalty, punishment

**Ban**:
A Sanction by an Administrator, until a date or forever, with a reason: the Member can no longer log in and every
Session ends.
_Avoid_: Block, suspension, lock

**Mute**:
A Sanction by a Moderator, until a date, with a reason: the Member keeps reading but cannot post in the forum.
_Avoid_: Silence, timeout

**Active sanction**:
A Sanction that is not lifted and has not run out: no end date, or an end date in the future. It is the only source of whether a Member is banned or muted; an expired Ban needs no job.
_Avoid_: Current ban, ban status

**Lift**:
To end a Sanction early (unban, unmute); the Sanction stays on record with the time and the account that lifted it.
_Avoid_: Remove, delete, revoke

**Session**:
One logged-in browser or device of an Account, from login until logout, revocation or 30 days without use; a Member can
list and end their Sessions.
_Avoid_: Refresh-token family (its technical form), device, login

**Token reuse**:
A refresh token that was already exchanged is shown again more than 10 seconds later (a second tab within 10 seconds is a
race, not reuse). The platform treats it as theft: the Session ends and the event is audited as `session.token-reused`.
_Avoid_: Replay, token theft

**Linked login**:
A Google or GitHub identity attached to an Account, so the Member can log in through that provider.
_Avoid_: Social login, OAuth account, connection

**Fake provider**:
The local stand-in for Google and GitHub, served by the application itself, that lets a developer or a test pick one of three test identities; it exists only with `OAUTH_FAKE_ENABLED=true` and only on a localhost URL.
_Avoid_: Mock login, test login

**Signing key**:
The RSA key pair with which Identity signs Access tokens, named by a key id (kid); `ACTIVE` signs, `RETIRING` (a rotated
key) is still accepted until its last token expired, `RETIRED` is gone. Its public half is published as a JWKS.
_Avoid_: Secret, certificate, JWT key

**Two-factor authentication**:
A 6-digit code from an authenticator app asked after the password (or after a Linked login); required for Staff,
optional for Members.
_Avoid_: 2FA code, OTP, MFA (in text for people)

**MFA ticket**:
A single-use token (5 minutes) that a password login gives instead of a session when the account has Two-factor authentication; it is exchanged with a code or a Recovery code for the session.
_Avoid_: Login token, 2FA token

**Recovery code**:
One of ten single-use codes shown once when Two-factor authentication is set up, accepted instead of a code when the app
is lost.
_Avoid_: Backup code

**Data export**:
A ZIP file of everything the platform holds about a Member, built on their request (at most once per 24 hours) and
downloaded once through a Single-use link.
_Avoid_: Takeout, download my data, GDPR export

**Account deletion**:
A Member's own request to delete their Account: the Account waits out the Grace period, then is anonymised.
_Avoid_: Account closure, deactivation

**Grace period**:
The 7 days between an Account deletion request and its execution; a login during them cancels the deletion.
_Avoid_: Cooling-off period, retention

**Deleted member**:
What remains of a deleted Account: its id and the Display name "Deleted member", kept so that forum posts stay readable.
_Avoid_: Ghost, anonymous

## Notification

**Account email**:
An email about the Member's own Account (verification, password reset, "already registered", email change, Invitation,
Data export ready, deletion scheduled); always sent, even past the Daily cap, and never turned off by preferences.
_Avoid_: Transactional email, system email

**Email template**:
The subject, HTML body and text body of one kind of email, with its named variables; seeded with the platform and
editable by an Administrator.
_Avoid_: Mail layout, message template

**Email delivery**:
One email to one address and its outcome: pending, sent, failed after retries, or discarded.
_Avoid_: Message, send, mail job

**Priority**:
The order in which Email deliveries are sent: Account emails, then notifications, digests and the newsletter.
_Avoid_: Queue, importance

**Daily cap**:
The most emails the platform sends in one UTC day, just under the email provider's free limit; Account emails always go,
the other Priorities wait for the next day.
_Avoid_: Quota, rate limit

## Admin

**Audit log**:
The record of every sensitive action on the platform, readable by Administrators and kept two years.
_Avoid_: Activity log, history

**Audit entry**:
One sensitive action in the Audit log: the Actor, the action, the Target, the IP address, the values before and after,
and the time.
_Avoid_: Audit event (the message that carries it), log line

**Actor**:
The Account that performed an audited action, or "system" for a scheduled job.
_Avoid_: User, author

**Target**:
What an audited action changed, named by its kind and id (an Account, a Session, a post).
_Avoid_: Subject, object

## Platform (operations terms Staff meet)

**Event**:
A fact one module announces after its change commits (an Account was registered, an Account was deleted), so that other
modules react to it later.
_Avoid_: Message, notification (a Notification is something a Member reads)

**Outbox**:
Where a module keeps its Events until every module that reacts to them has done so.
_Avoid_: Queue

**Inbox**:
A module's record of the Events it has already handled, so a repeated Event changes nothing.
_Avoid_: Processed list

**Dead letter**:
An Event that one module could not handle after its retries; it waits for an Administrator to send it again.
_Avoid_: Failed event, poison message

**Sensitive event**:
An Event that carries a Single-use link or an email address; it is deleted once handled and its Dead letter keeps no
copy, so it cannot be sent again.
_Avoid_: Secret event, private event
