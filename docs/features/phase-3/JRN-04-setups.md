# JRN-04 — Setups

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Done |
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

- [x] The owner's playbook: name, description, timeframe(s), rules (an ordered checklist), active or retired; a trade has at most one setup
- [x] Name 1–60 after trimming, unique per member (`setups_user_name_uq` → `409 SETUP_NAME_TAKEN`, also under concurrency); description ≤ 2 000 plain text; at least one timeframe, no duplicates; rules 0–20 items of 1–200 characters; confluences 0–20 items of 1–100 characters (decision 18); `400 VALIDATION_FAILED` otherwise (derived)
- [x] Rules keep their order exactly as sent; reordering is a PUT of the new list (derived)
- [x] Retiring (`active: false`) keeps the setup on its trades and in analytics; a retired setup cannot be chosen for a new trade (`409 SETUP_RETIRED`, built by JRN-02) and is absent from pickers; it can be made active again (derived)
- [x] A setup used by a trade cannot be deleted (`409 SETUP_IN_USE` from `trades_setup_fk`, decision 34); (hand-over to JRN-02) "a trade has at most one setup" is `trades.setup_id` with that foreign key, tested there (derived)
- [x] Another member's setup answers `404`, also for an Administrator's token; setups are added to the journal data export and the account deletion (derived)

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

Hand-over to JRN-02: `trades_setup_fk` on `journal.trades.setup_id` (the real `SETUP_IN_USE` test), `SETUP_RETIRED`
where a Trade picks a Setup, and the Trades' erasure above the Setups' line in `JournalAccountDeletion`.

### Slice C (frontend) and the export and deletion wiring — built

- **Backend wiring.** `SetupExport` (`setupsOf`: `SetupStore.findAllOf` mapped with `SetupView.of`) and `SetupErasure`
  (`eraseOf`: `SetupStore.deleteAllOf`) in `journal.setup.application`, as JRN-01's `InstrumentExport` and
  `InstrumentErasure`; one line each in `JournalDataExporter` (`"setups"`, after `"instruments"`) and
  `JournalAccountDeletion` (after the Instruments, so the Trades' line goes above all three). Tests:
  `JournalDataExporterTest` (with a new `FakeSetupStore`), `JournalAccountDeletionIT` (Setups deleted once, other
  members keep theirs, the export holds the owner's Setup with its order), `DataExportIT` (`journal.json` is
  `{"accounts":[],"instruments":[],"setups":[]}`).
- **Frontend.** `features/journal/setups/` (`api.ts` with `setupsKeys`, `types.ts`, `schemas.ts`,
  `components/OrderedListEditor.tsx`, `pages/SetupsPage.tsx`, `pages/SetupEditorPage.tsx`); routes `setups` and
  `setups/:id` (`new` creates) in `app/groups/journal.tsx`; menu entry "Setups" in `JOURNAL_MENU`. The list shows cards
  (name linking to the editor, Active or Retired badge, timeframe tags, rule and confluence counts, description) with an
  Active / Retired / All filter, Retire or Reactivate (a PUT of the loaded Setup with `active` flipped and its `version`)
  and Delete behind a confirmation that shows `SETUP_IN_USE` inside the dialog. The editor has name, description,
  timeframes as a checkbox group (a multi-select; sent shortest first), and rules and confluences as ordered lists: add
  (button or Enter), edit in place, remove, move up and down by buttons or Alt+ArrowUp / Alt+ArrowDown in the item's text
  box; the focus follows the moved item and a polite live region announces each move. Server field errors land on their
  field; `SETUP_NAME_TAKEN`, `CONFLICT` and `SETUP_NOT_FOUND` show as an alert.
- **Checks run.** `./mvnw -B clean verify -Dmodule=journal` (110 unit and boundary, 57 integration tests, JaCoCo check
  passed), `-Dmodule=identity` (220 tests, `DataExportIT` included), `spotless:apply` and `spotless:check`; frontend
  `format:check`, `lint`, `typecheck`, `test` (136 files, 760 tests), `build` with `check-bundles.mjs`. All green.

Decisions taken in slice C (closest to the documents):

- The editor is a page (`/journal/setups/:id`, `/journal/setups/new`) as §6 names it, not a dialog; an edit keeps the
  Setup's active flag, which the list's Retire and Reactivate change.
- Confluences use the same ordered-list editor as rules instead of chips: the order is kept by the API and the slice brief asked
  for ordered lists; the plan (JRN-05) picks from them in that order.
- The list asks for 24 cards per page (a grid of 1, 2 or 3 columns), not the API default of 20.
- `api.ts` is not regenerated in slice C: the API did not change since slice A.
