# JRN-04 — Setups

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | In progress |
| Depends on | — (its C slice after JRN-01's merge: the `journal` group and `JournalLayout`) |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-04 |

Slices: A journal · C frontend. Migration prefix `V2026121302`.

## 1. Goal

A member keeps their playbook: the Setups they trade, each with its rules as an ordered checklist and its typical
confluences. Trades, plans, the pre-trade checklist and analytics refer to them.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/setups?active=true\|false\|all&page&size` | `JOURNAL_USE` | — | `200 {items:[{id, name, description, timeframes, rules, confluences, active, version}], page, size, total}` by name | `400 VALIDATION_FAILED` |
| GET | `/api/v1/journal/setups/{id}` | `JOURNAL_USE` | — | `200 {setup}` | `404 SETUP_NOT_FOUND` |
| POST | `/api/v1/journal/setups` | `JOURNAL_USE` | `{name, description, timeframes, rules, confluences}` | `201 {setup}` (active) | `400`, `409 SETUP_NAME_TAKEN` |
| PUT | `/api/v1/journal/setups/{id}` | `JOURNAL_USE` | `{name, description, timeframes, rules, confluences, active, version}` | `200 {setup}` | `400`, `404 SETUP_NOT_FOUND`, `409 SETUP_NAME_TAKEN`, `409 CONFLICT` |
| DELETE | `/api/v1/journal/setups/{id}` | `JOURNAL_USE` | — | `204` | `404 SETUP_NOT_FOUND`, `409 SETUP_IN_USE` |

`timeframes` is a list of `M1 M5 M15 M30 H1 H4 D1 W1 MN1`; `rules` and `confluences` are lists of strings in order.
Method names: `listMySetups`, `getMySetup`, `createSetup`, `updateSetup`, `deleteSetup`.

## 3. Rules and acceptance criteria

- [ ] The owner's playbook: name, description, timeframe(s), rules (an ordered checklist), active or retired; a trade has at most one setup
- [ ] Name 1–60 after trimming, unique per member (`setups_user_name_uq` → `409 SETUP_NAME_TAKEN`, also under concurrency); description ≤ 2 000 plain text; at least one timeframe, no duplicates; rules 0–20 items of 1–200 characters; confluences 0–20 items of 1–100 characters (decision 18); `400 VALIDATION_FAILED` otherwise (derived)
- [ ] Rules keep their order exactly as sent; reordering is a PUT of the new list (derived)
- [ ] Retiring (`active: false`) keeps the setup on its trades and in analytics; a retired setup cannot be chosen for a new trade (`409 SETUP_RETIRED`, built by JRN-02) and is absent from pickers; it can be made active again (derived)
- [ ] A setup used by a trade cannot be deleted (`409 SETUP_IN_USE` from `trades_setup_fk`, decision 34); (hand-over to JRN-02) "a trade has at most one setup" is `trades.setup_id` with that foreign key, tested there (derived)
- [ ] Another member's setup answers `404`, also for an Administrator's token; setups are added to the journal data export and the account deletion (derived)

## 4. Data and events

DATABASE §7 `setups` (S, V): `user_id`, `name`, `description`, `timeframes JSONB` (list), `rules JSONB` (ordered list),
`confluences JSONB` (list), `active`; `setups_user_name_uq`, `setups_id_user_uq`. Migration
`V202612130200__journal_setups.sql`. Package `journal.setup`. No event.

## 5. Security

`JOURNAL_USE`; `user_id = :sub` on every statement. Texts are plain text. Not audited.

## 6. Frontend

Journal chunk: `/journal/setups` (cards with name, timeframes, rule count, active badge; filter active/retired) and
`/journal/setups/:id` editor (name, description, timeframe checkboxes, rule list with add, remove, move up and down by
keyboard and buttons, confluence chips), menu entry "Setups". Tests: the editor keeps the rule order, a duplicate name
shows the server error.

## 7. Result

### Slice A (journal backend) — built

Files: migration `journal/V202612130200__journal_setups.sql`; package `journal.setup`: `domain` (`Setup`, `SetupDetails`,
`Timeframe`, `SetupRejectedException`), `application` (`MySetups`, `SetupStore`, `SetupView`, `SetupPage`,
`SetupCommand`, `ActiveFilter`, `SetupErrorCode`, `SetupNameTakenException`, `SetupInUseException`), `infrastructure`
(`JdbcSetupStore`, `SetupConfig`), `api` (`SetupController`, `CreateSetupRequest`, `UpdateSetupRequest`); tests
`SetupDetailsTest`, `SetupTest`, `ActiveFilterTest`, `SetupsIT` (26 cases); `docs/DATABASE.md` (`setups` row);
`frontend/src/shared/api/errorMessages.ts` (three lines, so `typecheck` stays green); `api.ts` regenerated. No event, no
job, no environment variable, no audit (decision 30).

API as §2. Operation ids `listMySetups`, `getMySetup`, `createSetup`, `updateSetup`, `deleteSetup`. Error codes
`SETUP_NOT_FOUND` (404), `SETUP_NAME_TAKEN` (409), `SETUP_IN_USE` (409), plus `VALIDATION_FAILED` and `CONFLICT` (stale
`version`). Every answer is `Cache-Control: private, no-store`.

Decisions taken (closest to the documents):

- `active` of the list defaults to `true` (pickers and the default page show active Setups); any value other than
  `true`/`false`/`all` is `400 VALIDATION_FAILED`. Default `size` 20, at most 100. Order: `lower(name)`, `name`, `id`.
- Name uniqueness is exact (`UNIQUE (user_id, name)` after trimming), as DATABASE §7 names it without `lower()` (unlike
  `instruments_user_symbol_uq`); "Breakout" and "breakout" are two Setups.
- Timeframes are a set: stored and answered shortest first (`M1` … `MN1`), whatever order was sent; a repeated one is
  `400`. Values are matched case-insensitively. Rules and confluences keep the order sent; every item is trimmed and a
  blank item is `400`. Duplicate confluences or rules are not refused (no rule asks for it).
- A blank description is stored as null (`description` is `@Nullable` in the API).
- A PUT that changes nothing writes nothing and keeps the version.
- `SETUP_IN_USE` comes only from `trades_setup_fk` (no pre-check: `journal.trades` does not exist yet). `SetupsIT`
  shows the translation with a stand-in table carrying a foreign key of that name; JRN-02 tests it against
  `journal.trades` (hand-over).
- `SETUP_RETIRED` is not defined here: JRN-02 adds it where a Trade picks a Setup. JRN-02 reads the Setup through
  `SetupStore.findOwned(userId, id)` (`Setup.active()`), inside the module.

To add after JRN-01's merge (orchestrator; JRN-01 builds both places):

- `JournalDataExporter`: a `setups` list in `journal.json`, from `SetupStore.findAllOf(userId)` (the owner's Setups by
  name) mapped with `SetupView.of(setup)` (id, name, description, timeframes, rules, confluences, active, version).
- `JournalAccountDeletion` (`journal.account-deletion` on `identity.user.deleted`): `SetupStore.deleteAllOf(userId)`,
  run after the account's trades are deleted (trades refer to setups through `trades_setup_fk` once JRN-02 adds it);
  idempotent (a second run deletes 0 rows). Add a case to JRN-01's deletion and export tests.

Commands: `./mvnw -B clean verify -Dmodule=journal` — BUILD SUCCESS (39 unit/boundary tests, 26 `SetupsIT`, JaCoCo
check passed); `./mvnw spotless:apply && ./mvnw spotless:check` — BUILD SUCCESS; `sh scripts/gen-api.sh` — done;
`corepack pnpm typecheck` and `format:check` — pass.

Slice C (frontend) follows after JRN-01's merge.
