# IDN-15 — Trust levels

| | |
|---|---|
| Phase | 2 — Community |
| Module | identity (+ frontend) |
| Status | Done |
| Depends on | FRM-13, ADM-05 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, IDN-15 |

Slices: A identity · C frontend

## 1. Goal

Every night Members move between trust levels 0 to 2 by what they did in the forum; an Administrator can set level 3 or lock any level;
the level shows on the profile and drives the forum's limits (FRM-14, FRM-12).

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| PUT | `/api/v1/admin/users/{id}/trust-level` (`setUserTrustLevel`) | `USER_MANAGE` (`mfa: true`) | `{level: 0..3, locked: boolean}` | `200 {trustLevel, trustLevelLocked}` | `400 VALIDATION_FAILED`, `403`, `404 NOT_FOUND` (absent, deleted) |
| GET | `/api/v1/public/members/{handle}` | public | — | adds `trustLevel` to the existing profile response | `404` |

## 3. Rules and acceptance criteria

- [x] ADR 0012 levels 0–3 recomputed nightly from `forum.facade.ForumActivity`; level 3 and manual locks set by Administrators; level changes publish `identity.user.changed` and are shown on profiles
- [x] Rules (ADR 0012), thresholds read from `admin.facade.SiteSettings` on each run: level 1 needs read time ≥ 30 minutes, replies ≥ 5 and ≥ 2 days since registration; level 2 needs level 1's conditions and replies ≥ 20, ≥ 10 days since registration and no upheld report; the result is the highest level met (0, 1 or 2) and may go down as well as up; days come from `users.created_at` (derived)
- [x] The job never promotes to 3, never touches an account at level 3 or with `trust_level_locked`, and skips `PENDING_VERIFICATION`, `DELETION_SCHEDULED` and `DELETED` accounts (derived)
- [x] Job `identity.trust-levels` (nightly 02:30 UTC, cron `platform.identity.trust-levels-cron`, disabled in tests, `@SchedulerLock(name = "identity.trust-levels")`): pages of 500 accounts by id, one batched `ForumActivity` call per page (B4), a short transaction per page; idempotent, a second run changes nothing (derived)
- [x] Each changed account: `users.trust_level` updated, `identity.user.changed {userId, changed: ["trustLevel"]}` and audit `user.trust-level-changed` (actor `system`, target `user`/id, `before`/`after` `{level, locked}`) in the same transaction (derived)
- [x] Administrator override: `level` 0–3 and `locked`; level 3 is always stored with `locked = true`; `locked: false` at a level below 3 lets the next night recompute it; same event and audit entry with the Administrator as actor; no change → no event, no audit (derived)
- [x] The public profile and the staff user page show the level and, to staff only, whether it is locked (derived)
- [x] (hand-over from FRM-13) `ForumActivity` is the only source of counts: read time, replies (hidden excluded), upheld reports; identity never reads `forum.*` tables (`ModuleSqlBoundaryTest`); the job test replaces the facade with a stub holding exact numbers on both sides of every threshold
- [x] (hand-over from ADM-05) thresholds come from `SiteSettings` keys and defaults of ADR 0012; a test lowers them and the next run promotes a Member who did not qualify before

## 4. Data and events

No migration expected: `users.trust_level` (0–3, `users_trust_level_chk`) and `trust_level_locked` exist (identity `V202612070140`); reserved prefix `V2026121219`. Publishes `identity.user.changed` (`["trustLevel"]`, ARCHITECTURE §6.4 row exists) and
`identity.audit.recorded`; subscribes nothing. Reads `forum.facade.ForumActivity` and `admin.facade.SiteSettings`. Job row exists in ARCHITECTURE §11. `MemberDirectory.find` already returns `trustLevel` (CMS-01).

## 5. Security

`USER_MANAGE` with a second factor on the override; the level is not a claim in the access token (the forum reads `MemberDirectory` on every write, plan decision 11), so a change applies at once. Targets must be live accounts. Audit `user.trust-level-changed` for every change, job or human.
The nightly job logs counts only, never ids or activity numbers.

## 6. Frontend

Account and profile: `MemberPage` (public chunk) shows a "Trust level n" badge. Admin group: on the user page of ADM-01 a "Trust level" card with the level, a locked toggle and a select 0 to 3 (`<Can perm="USER_MANAGE">`), a confirmation for level 3, the error text for `400`/`404`. Tests for the badge and the card.

## 7. Result

**Slice A (identity).** Package `identity.trustlevel`. Domain `TrustLevels` (the rule: the highest of 0, 1, 2 met; level
2 needs level 1's conditions; days are whole days since `users.created_at`; the override stores level 3 always locked)
and `TrustThresholds` (ADR 0012's values). `TrustLevelJob` (`@Scheduled` cron `platform.identity.trust-levels-cron`,
default `0 30 2 * * *` UTC, `-` in tests; `@SchedulerLock(name = "identity.trust-levels", lockAtMostFor = "PT2H")`) reads
the six `trust.*` keys of `SiteSettings` once per run (ADM-05 had already added them with ADR 0012's defaults; no key
added) and calls `RecomputeTrustLevels.recomputePage` per page: one `@Transactional` call that reads up to 500 candidates
by id after the previous page's last id (`ACTIVE`, `trust_level < 3`, not locked; the other statuses, level 3 and
locked accounts are never read nor sent to the facade), makes one `ForumActivity.activityOf` call, and per changed
account runs a conditional `UPDATE … WHERE id AND trust_level = <read> AND <still a candidate>`, so an override or a
status change committed since the read wins; only a row that changed gets `identity.user.changed {userId, changed:
["trustLevel"]}` and the audit `user.trust-level-changed` (actor `system`, `before`/`after {level, locked}`) in the same
transaction. The run logs the two counts only. `PUT /api/v1/admin/users/{id}/trust-level` (`setUserTrustLevel`,
`TrustLevelController` → `SetTrustLevel`, `USER_MANAGE`; the `mfa` rule comes from `MfaRequiredFilter`) validates
`{level: 0..3, locked}` (both required), locks the live account row (`FOR UPDATE`; absent or `DELETED` → `404
NOT_FOUND`), and writes nothing when level and lock are unchanged; else the row, the event and the audit (actor = the
Administrator, with the IP). Only the account row is locked, so the identity lock order holds. `GET
/api/v1/public/members/{handle}` already returned `trustLevel` (IDN-11); the lock is not on it. The staff user page
(`GET /api/v1/admin/users/{id}`, `UserDetail`) adds `trustLevel` and `trustLevelLocked`. No migration (prefix
`V2026121219` unused), no new environment variable (the cron is a property, as the other identity crons).
Decisions: a change of the lock alone (same level) is a change: it publishes `["trustLevel"]` and is audited; banned
accounts (a sanction, not a status) are recomputed like any `ACTIVE` account; the job's page transaction holds the
facade read too (the facade runs in the caller's transaction, read only). Tests: `TrustLevelsTest` (both sides of every
threshold), `TrustLevelJobTest` (1001 accounts → three facade calls of 500/500/1, moves up and down, skips, idempotent
second run, lowered thresholds through `SiteSettings`), `SetTrustLevelTest`, `TrustLevelIT` (PostgreSQL, the facade
replaced by a stub: exact levels around every threshold, down moves, skips never asked, second run, the row and both
outbox rows share one `xmin` (one transaction), lowered `trust.level1.*` rows promote, the override's success, level 3
forced locked, no change → no event or audit, `400` for level 4/-1/missing fields, `403` Member and Moderator,
`MFA_REQUIRED` for an Administrator without `mfa`, `404` absent and deleted, the public profile and the staff page);
`UserAdminControllerTest` asserts the two new fields.
Hand-over to slice C: `PUT /api/v1/admin/users/{id}/trust-level` body `{level, locked}` → `{trustLevel,
trustLevelLocked}`; `UserDetail.trustLevel`, `UserDetail.trustLevelLocked`; `PublicProfile.trustLevel` (regenerated
`api.ts`).

**Slice C (frontend).** `MemberPage` (public chunk) already showed the "Trust level n" badge from IDN-11's
`PublicProfile.trustLevel`; its test now asserts it. On the ADM-01 staff user page a `TrustLevelCard` (`features/admin/users`)
sits above the tabs: with `USER_MANAGE` (`<Can>`) a react-hook-form + zod form (`trustLevelSchema`: level 0 to 3, level 3
needs `locked`) with a "Level" select (Trust level 0 to 3), a "Locked" switch and "Save trust level" (disabled while
nothing changed); choosing level 3 turns the switch on and disables it; saving level 3 opens a confirmation
(`ConfirmActionDialog`, antd `Modal` moves the focus into the dialog and back) that explains level 3 is always locked; the
server's refusal shows as the mapped `errorMessages.ts` text (`VALIDATION_FAILED`, `NOT_FOUND`, `MFA_REQUIRED`) in the card,
or in the dialog for level 3. Without `USER_MANAGE` the card shows the level and the lock state as text (the page itself is
staff-only). `useSetTrustLevel(id)` in `api.ts` writes the answer `{trustLevel, trustLevelLocked}` into the cached
`usersKeys.detail(id)` and invalidates `usersKeys.all`; `types.ts` aliases `TrustLevelRequest`/`TrustLevelResponse`.
No new error code, route or package. Tests: `MemberPage.test.tsx` (badge), `UserDetailPage.test.tsx` (save level and lock;
level 3 forces the lock and asks for confirmation; cancel sends nothing; `400`/`404`/`MFA_REQUIRED` texts in the card and
`404` in the dialog), `TrustLevelCard.test.tsx` (read only without `USER_MANAGE`; controls with it).
