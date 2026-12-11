# IDN-15 — Trust levels

| | |
|---|---|
| Phase | 2 — Community |
| Module | identity (+ frontend) |
| Status | Planned |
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

- [ ] ADR 0012 levels 0–3 recomputed nightly from `forum.facade.ForumActivity`; level 3 and manual locks set by Administrators; level changes publish `identity.user.changed` and are shown on profiles
- [ ] Rules (ADR 0012), thresholds read from `admin.facade.SiteSettings` on each run: level 1 needs read time ≥ 30 minutes, replies ≥ 5 and ≥ 2 days since registration; level 2 needs level 1's conditions and replies ≥ 20, ≥ 10 days since registration and no upheld report; the result is the highest level met (0, 1 or 2) and may go down as well as up; days come from `users.created_at` (derived)
- [ ] The job never promotes to 3, never touches an account at level 3 or with `trust_level_locked`, and skips `PENDING_VERIFICATION`, `DELETION_SCHEDULED` and `DELETED` accounts (derived)
- [ ] Job `identity.trust-levels` (nightly 02:30 UTC, cron `platform.identity.trust-levels-cron`, disabled in tests, `@SchedulerLock(name = "identity.trust-levels")`): pages of 500 accounts by id, one batched `ForumActivity` call per page (B4), a short transaction per page; idempotent, a second run changes nothing (derived)
- [ ] Each changed account: `users.trust_level` updated, `identity.user.changed {userId, changed: ["trustLevel"]}` and audit `user.trust-level-changed` (actor `system`, target `user`/id, `before`/`after` `{level, locked}`) in the same transaction (derived)
- [ ] Administrator override: `level` 0–3 and `locked`; level 3 is always stored with `locked = true`; `locked: false` at a level below 3 lets the next night recompute it; same event and audit entry with the Administrator as actor; no change → no event, no audit (derived)
- [ ] The public profile and the staff user page show the level and, to staff only, whether it is locked (derived)
- [ ] (hand-over from FRM-13) `ForumActivity` is the only source of counts: read time, replies (hidden excluded), upheld reports; identity never reads `forum.*` tables (`ModuleSqlBoundaryTest`); the job test replaces the facade with a stub holding exact numbers on both sides of every threshold
- [ ] (hand-over from ADM-05) thresholds come from `SiteSettings` keys and defaults of ADR 0012; a test lowers them and the next run promotes a Member who did not qualify before

## 4. Data and events

No migration expected: `users.trust_level` (0–3, `users_trust_level_chk`) and `trust_level_locked` exist (identity `V202612070140`); reserved prefix `V2026121219`. Publishes `identity.user.changed` (`["trustLevel"]`, ARCHITECTURE §6.4 row exists) and
`identity.audit.recorded`; subscribes nothing. Reads `forum.facade.ForumActivity` and `admin.facade.SiteSettings`. Job row exists in ARCHITECTURE §11. `MemberDirectory.find` already returns `trustLevel` (CMS-01).

## 5. Security

`USER_MANAGE` with a second factor on the override; the level is not a claim in the access token (the forum reads `MemberDirectory` on every write, plan decision 11), so a change applies at once. Targets must be live accounts. Audit `user.trust-level-changed` for every change, job or human.
The nightly job logs counts only, never ids or activity numbers.

## 6. Frontend

Account and profile: `MemberPage` (public chunk) shows a "Trust level n" badge. Admin group: on the user page of ADM-01 a "Trust level" card with the level, a locked toggle and a select 0 to 3 (`<Can perm="USER_MANAGE">`), a confirmation for level 3, the error text for `400`/`404`. Tests for the badge and the card.

## 7. Result
