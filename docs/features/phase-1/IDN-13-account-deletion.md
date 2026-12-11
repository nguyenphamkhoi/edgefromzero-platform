# IDN-13 — Account deletion

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ notification subscribers, + frontend) |
| Status | Done |
| Depends on | IDN-08, IDN-12, NTF-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-13 |

## 1. Goal

A member deletes their own account: after a 7-day grace period, during which a login cancels it, the account is
anonymised, its personal data is deleted in every module, and the email can register again.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/me/deletion` | authenticated (also `mfa: false` staff) | `{password?}` | `202 {deletionDueAt}`, refresh cookie cleared | `400 VALIDATION_FAILED`, `400 CURRENT_PASSWORD_INVALID`, `403 RECENT_LOGIN_REQUIRED`, `409 LAST_ADMINISTRATOR`, `429 RATE_LIMITED` |

There is no cancel endpoint: a completed login cancels (plan decision 23).

## 3. Rules and acceptance criteria

- [x] Request with the password (or a fresh OAuth login); 7-day grace, cancellable by logging in; then
      `identity.user.deleted`: journal and uploads deleted, notifications and subscriptions deleted, forum posts kept
      under "deleted member" with the profile removed, posts by an Author reassigned to the site; the email is freed
- [x] Re-authentication (plan decision 22): an account with a credential must send its current password (missing or
      wrong → `400 CURRENT_PASSWORD_INVALID`, counted before the check on IDN-07's `password:acct:<id>`, 5 per 15 min →
      `429`); an account without a credential (OAuth-only) needs a current session created less than 10 minutes ago
      (`platform.identity.deletion-recent-login`, `PT10M`), else `403 RECENT_LOGIN_REQUIRED`; no new column (derived)
- [x] Request (one transaction): status `DELETION_SCHEDULED`, `deletion_due_at` = now + grace
      (`platform.identity.deletion-grace`, `P7D`, variable `PLATFORM_IDENTITY_DELETION_GRACE`); every session of the
      account revoked and this browser's cookie cleared (plan decision 23); `identity.user.deletion-scheduled`; audit
      `user.deletion-requested` (`after {deletionDueAt}`) (derived)
- [x] The last Administrator cannot schedule its deletion: an account holding ADMIN while no other live account (status
      not `DELETED` and not `DELETION_SCHEDULED`) holds it → `409 LAST_ADMINISTRATOR`, under the lock of IDN-10's check;
      IDN-10's last-Administrator count also excludes `DELETION_SCHEDULED` accounts (this feature changes the filter and
      adds the case to IDN-10's test) (derived)
- [x] Cancel (plan decision 23): when `SessionStarter` (IDN-03) starts a session for a `DELETION_SCHEDULED` account
      (password login, `login/totp` after the TOTP step, OAuth callback), one conditional `UPDATE … WHERE status =
      'DELETION_SCHEDULED' AND deletion_due_at > now` sets the status back (`ACTIVE` when `email_verified_at` is set,
      else `PENDING_VERIFICATION`) and clears `deletion_due_at`; audit `user.deletion-cancelled` (actor = the account);
      a password step that only returns an MFA ticket cancels nothing (derived)
- [x] After `deletion_due_at` the grace is over: a login is refused like a `DELETED` account (`401 INVALID_CREDENTIALS`,
      OAuth → `OAUTH_FAILED`), even before the job ran (derived)
- [x] Forgot/reset password (IDN-06) and the email-change confirm (IDN-07) work during the grace and leave
      `DELETION_SCHEDULED` unchanged; the login that follows cancels (derived)
- [x] Job `identity.deletions` hourly (`platform.identity.deletions-cron`, disabled in tests): due accounts (`status =
      'DELETION_SCHEDULED' AND deletion_due_at <= now`), 50 per round, each in its own transaction with `FOR UPDATE SKIP
      LOCKED` and the status re-checked under the lock (derived, ARCHITECTURE §11)
- [x] Anonymise the `users` row (plan decision 24): `email`, `handle`, `bio`, `website_url`, `avatar_key`,
      `email_verified_at`, `last_login_at`, `deletion_due_at` nulled, `display_name = 'Deleted member'`, status
      `DELETED`; the id stays valid for other modules (derived)
- [x] Delete the identity rows of the account: `user_roles`, `credentials`, `oauth_links`, `sessions` and their
      `refresh_tokens`, `one_time_tokens`, `totp_factors`, `recovery_codes`, `sanctions` of the account, `data_exports`,
      the `attempt_counters` keyed by its id or its email hash; after the commit the avatar file and the export ZIPs are
      deleted from `FileStorage` (derived)
- [x] In the same transaction: `identity.user.deleted` and audit `user.deleted` (actor `system`, no personal data in
      `before`/`after`). The audit log keeps earlier entries about the account until its 2-year retention (ARCHITECTURE
      §7.3, DATABASE §2.5) (derived)
- [x] The email is freed: a new registration with the same address creates a new account (the unique indexes of IDN-01
      are partial on live accounts) (derived, gap 6)
- [x] Slice B: notification's `notification.account-email` subscriber (IDN-01) handles
      `identity.user.deletion-scheduled` → `ACCOUNT_DELETION_SCHEDULED` through `sendNow` (`deletionDate` formatted in
      the payload's time zone, `loginUrl`); a new subscriber `notification.account-deletion` on `identity.user.deleted`
      deletes the account's `email_deliveries` rows (`user_id`); Phase 2 adds notifications, preferences and newsletter
      subscriptions to it (derived)
- [x] The parts of the criterion owned by later modules (journal and its uploads, forum posts and subscriptions, posts
      reassigned to the site) are each phase's own `identity.user.deleted` subscriber and are checked there; in Phase 1
      those modules hold no data (derived, gap 15)
- [x] Tests: request with the password (status, due date, sessions revoked, cookie cleared, events and audit in the
      outbox), missing and wrong password, the sixth wrong password (`429`), OAuth-only with a fresh and a stale session
      (clock), last Administrator (`409`); login cancels (password, TOTP step, OAuth through the fake provider), login
      after the due date refused; the job anonymises and deletes every row above, the avatar file is gone, the same
      email registers again; a two-thread test: a login and the job on an account at its due time → exactly one outcome;
      duplicate delivery of both events (one email, no error)

## 4. Data and events

Migration `V202612070430__identity_users_deletion_due_index.sql` (the next pre-assigned version after IDN-12's
`V202612070420`; DATABASE §4): partial index `users_deletion_due_idx` on `users (deletion_due_at)` where `status =
'DELETION_SCHEDULED'` (the column exists from IDN-01). DATABASE §4 notes the anonymised row.

Events (ADR 0025, ARCHITECTURE §6.4): `identity.user.deletion-scheduled` v1 sensitive `{userId, email, displayName,
timeZone, deletionDueAt, loginUrl}`; `identity.user.deleted` v1 `{userId}`; `identity.audit.recorded`
(`user.deletion-requested`, `user.deletion-cancelled`, `user.deleted`). The §6.4 rows are corrected:
`deletion-scheduled` → notification (the email); `deleted` → notification in Phase 1, content, forum and journal in
their phases. `identity.deletions` gets its settings in ARCHITECTURE §11; `PLATFORM_IDENTITY_DELETION_GRACE` in
LOCAL_DEVELOPMENT.md.

## 5. Security

Re-authentication before an irreversible action; the request ends every session, so a stolen session cannot cancel it
silently (cancelling needs the credentials). Data-level: only the caller's own account (`sub`), no id in the path. Audit
of request, cancel and execution. No email or IP in logs; the address travels only in the sensitive event.

## 6. Frontend

`account` chunk: section "Delete my account" of `/account/privacy` (`PrivacyPage`, IDN-12): what is deleted and what is
kept, the 7-day grace, a password field ("leave empty if you sign in only with Google or GitHub"), a confirmation dialog
(focus trapped, keyboard usable). On `202`: clear the auth store, go to `/login` with the notice "Your account will be
deleted on <date>. Log in before then to cancel." `RECENT_LOGIN_REQUIRED` → "Log out, log in again with Google or
GitHub, then delete within 10 minutes"; error codes in `errorMessages.ts`.

## 7. Result

Built in lite mode on `feat/IDN-13-account-deletion` (slices A, B, C), after IDN-12.

**Files changed in summary.** Identity, new feature package `deletion/{api,application,infrastructure}`:
`DeletionController` (`POST /api/v1/me/deletion`), `RequestDeletion` (+ `Writer`), `CancelDeletionOnLogin`,
`ExecuteDeletion`, `DeletionJob` (`identity.deletions`), `DeletionStore`/`DeletionCancelStore` with `JdbcDeletionStore`,
`DeletionEvents`; `Login` and `LoginTotp` call `CancelDeletionOnLogin.cancelIfScheduled(userId, now)` before they start a
session; `LoginAccounts.findByEmail(email, now)` hides an account past its due date; `IdentityErrorCode.RECENT_LOGIN_REQUIRED`;
`JdbcRoleStore.countLiveAdministrators` also excludes `DELETION_SCHEDULED`; `application.yml` and the test properties.
Notification: `AccountDeletionSubscribers`, `EmailDeliveryErasure`, `EmailDeliveries.deleteOfUser`. Frontend:
`DeleteAccountSection` on `PrivacyPage`, `useRequestDeletion`, the deletion notice on `LoginPage`, two error messages,
regenerated `api.ts`. Docs: ARCHITECTURE §6.4 (the two rows corrected, the audit actions) and §11, DATABASE §4,
LOCAL_DEVELOPMENT.

**Migration.** `V202612101800__identity_users_deletion_due_index.sql` (`users_deletion_due_idx`; the prefix `V2026121018`
was assigned to this worker, the spec's `V202612070430` is superseded).

**Events.** `identity.user.deletion-scheduled` v1 (sensitive; only notification subscribes), `identity.user.deleted` v1,
audit `user.deletion-requested`, `user.deletion-cancelled`, `user.deleted`.

**Commands and results.** `./mvnw -B clean verify -Dit.requireDocker=true -Dmodule=identity`: 571 unit and boundary tests
(1 skipped, as before) and 134 integration tests green; `-Dmodule=notification`: 80 unit and 37 integration tests green;
`spotless:apply` and `spotless:check` green; frontend `format:check`, `lint`, `typecheck`, `build` green, `test` 174 green
(31 files); `sh scripts/gen-api.sh` regenerated `api.ts`. The two-thread test (`DeletionIT`: a login pinned just before the
due time against the job at the due time, six rounds, exactly one outcome per round) is green.

**Deviations.**
1. The subscribers are named per event, `notification.deletion-scheduled-email` and `notification.account-deletion`, not the
   spec's single `notification.account-email` (same convention as IDN-01 and IDN-06).
2. The cancel is called from `Login` and `LoginTotp` (the orchestrator's instruction), not from inside `SessionStarter`; it
   runs in its own short transaction before `SessionStarter.start`. It is the guard against the job: when its conditional
   `UPDATE` changes nothing and the account is `DELETED` or past `deletion_due_at`, it throws `INVALID_CREDENTIALS`.
3. `time_zone` is also set to NULL when the row is anonymised (the spec's list omits it; it is personal data).
4. A second deletion request for an account that is already `DELETION_SCHEDULED` (a second tab with a valid access token)
   answers `202` with the existing due date and writes nothing again.
5. `RequestDeletion` takes the administrator row locks before the account row lock, the order IDN-10's role change uses, so
   the two cannot deadlock; the check is `countLiveAdministrators() <= 1` on a live Administrator.
6. The frontend navigates to `/login` first and clears the session after (`forgetSession()`), so the route guard cannot
   redirect before the notice arrives; the notice travels in the router state (`deletionDueAt`).

**OAuth hand-overs (closed after IDN-08 landed).** `OAuthSignIn` calls `CancelDeletionOnLogin.cancelIfScheduled(userId, now)`
after the ban check and before `SessionStarter.start`, as `Login` does; an account past its due date (the use case throws
`INVALID_CREDENTIALS`) ends in `OAuthRefusedException(ACCOUNT_DELETED)`, so the browser gets `OAUTH_FAILED`. With a second
factor owed the callback issues the MFA ticket without cancelling, and `LoginTotp` cancels once the factor is proven
(the same order as the password login); there an account past its due date is refused at the second-factor step. A
`DELETED` account is already refused by `OAuthAccountLinker`. `JdbcDeletionStore.deleteAccountRows` also deletes the
account's `identity.oauth_links` rows, so the same Google or GitHub account registers a new account afterwards.
`OAuthDeletionIT` (fake provider, full redirect chain, times from the application clock) covers: cancel by OAuth login;
an OAuth-only account asking with a fresh session (`202`) and a stale one (`RECENT_LOGIN_REQUIRED`); OAuth login after the
due date (`OAUTH_FAILED`, nothing cancelled, no session); the job deleting the link and a new registration afterwards.
ADM-01's user list and detail already handle `DELETION_SCHEDULED` (status filter) and `DELETED` (email and handle null);
no change needed. Integration run: identity 612 unit (1 skipped) and 185 integration tests, notification 80 and 37, app 36
and 10, all green. The export of the OAuth links in IDN-12's `AccountData` stays with the orchestrator (IDN-08 follow-up).

- Review fix: the job skips an account under an active ban (`lifted_at IS NULL AND (until IS NULL OR until > now)`) and takes it
  once the ban is lifted or over: executing it deleted the `sanctions` rows and freed the address, so a ban ended with the account.
  The account stays `DELETION_SCHEDULED` (login refused, address held) meanwhile; a permanently banned member's data therefore stays
  until a moderator lifts the ban, which is an open point for the owner (a privacy-policy decision). Test: `DeletionIT`.
- Review fix: `OAuthSignIn` refuses a past-due account before issuing an MFA ticket too (`CancelDeletionOnLogin.requireNotPastDue`,
  `OAUTH_FAILED`), see IDN-08.

**Checks that could not run.** None.
