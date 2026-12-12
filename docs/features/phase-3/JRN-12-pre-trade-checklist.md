# JRN-12 — Pre-trade checklist

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Done |
| Depends on | JRN-04, JRN-05, JRN-09 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-12 |

Slices: A journal · C frontend. Migration prefix `V2026121310` (no migration expected).

## 1. Goal

When planning a trade, the member answers a checklist built from the chosen setup's rules and from their own most
frequent recent mistakes; the answers stay with the trade.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/checklist?setupId` | `JOURNAL_USE` | — | `200 {items:[{itemKey, text, source}]}`: the setup's rules in order, then up to three "Avoid: <mistake>" items | `404 SETUP_NOT_FOUND` |

`source` is `SETUP_RULE` or `AVOID_MISTAKE`; `itemKey` is `rule:<setupId>:<position>` or `avoid:<mistakeId>`. Answers
are saved with the plan (`PUT /api/v1/journal/trades/{id}/plan`, `checklist`, JRN-05). Method name: `getMyChecklist`.

## 3. Rules and acceptance criteria

- [x] Built from the setup's rules plus "avoid <mistake>" items for the 3 most frequent mistakes of the last 30 closed trades; answered when planning a trade; answers stored with the trade
- [x] Without `setupId` only the "avoid" items; a retired setup still gives its rules (the trade may already have it); another member's setup → `404` (derived)
- [x] The 30 closed trades are the member's latest by `closed_at` over every account; mistakes are counted per trade once, by their current id (after merges), retired ones excluded; ties by the most recent use, then name; fewer than three mistakes give fewer items; no closed trade gives none (derived)
- [x] (hand-over from JRN-05) answers `YES`, `NO` or `NA` are stored in `trade_checklist_answers` with the item's text at the time, so a later change of the setup or a merge does not change a trade's answers; a `NO` does not block anything (derived)
- [x] Unit test of the item builder with a fixture of 32 closed trades; integration test of the endpoint with another member's setup → `404`, also for an Administrator's token (derived)

## 4. Data and events

No table: reads `setups`, `trades`, `trade_mistakes`, `mistakes`; answers in JRN-05's `trade_checklist_answers`. One
query for the top mistakes (`… ORDER BY closed_at DESC LIMIT 30` as a sub-select, grouped by `mistake_id`). Package
`journal.checklist` (`ChecklistBuilder` in domain). No event.

## 5. Security

`JOURNAL_USE`; `user_id = :sub`. Not audited.

## 6. Frontend

Journal chunk: `PreTradeChecklist` in `PlanForm`'s checklist slot (loaded for the chosen setup and reloaded when it
changes; Yes / No / N/A per item, keyboard reachable; answers kept for items whose key still exists); the new-trade form's
plan section shows it too; the trade page shows the stored answers with their texts. Tests: items follow the setup,
answers are sent with the plan, stored answers render after a setup change.

## 7. Result

Built in slices A (journal) and C (frontend). No migration, no event, no job, no environment variable, no new error
code.

- **A.** Package `journal.checklist`: `domain` (`ChecklistItem` with `Source`, `ClosedTrade` with `UsedMistake`,
  `ChecklistBuilder`), `application` (`MyChecklist.getMyChecklist`, `ChecklistStore`, `ChecklistView`),
  `infrastructure` (`JdbcChecklistStore`), `api` (`ChecklistController`, operation `getMyChecklist`, `private,
  no-store`). The Setup is read through the setup package's `SetupStore.findOwned` (same module), so another Member's or
  an unknown Setup is `404 SETUP_NOT_FOUND` and a retired one still gives its Rules. Tests: `ChecklistBuilderTest` (the
  fixture of 32 Closed trades, no Setup, no Closed trade, fewer than three, name ties, the 31st trade not counted),
  `MyChecklistTest` (on `FakeSetupStore`), `ChecklistIT` (8 cases: Rules then the top three with a merge counted under
  its target and a retired Mistake left out, the window of 30 over two accounts with an open trade not counted, retired
  Setup and no Closed trade, a malformed id, forbidden and unauthenticated, another member's Setup `404` also for an
  Administrator, unknown Setup, answers stored with the Plan keep their texts after the Setup's Rule changes).
- **C.** `features/journal/checklist/` (`api.ts` with `checklistKeys` and `useChecklist`, `types.ts`, `schemas.ts` with
  `answersForSetup` and `withAnswer`, `components/PreTradeChecklist.tsx`): Yes / No / N/A per item as a keyboard-
  reachable radio group named by the item, a Clear link, "Answered as: <text>" when a stored answer's text differs from
  the item's current text, and "Earlier answers" (read-only, kept and sent back) for stored answers whose item is no
  longer listed. It replaces the read-only list in `PlanForm`'s `checklistSlot` and fills the `checklistSlot` of the new
  trade's plan section (`NewTradePage`). Tests: `schemas.test.ts`, three new `PlanForm` tests (items follow the setup,
  answers sent with the plan and kept for the "avoid" items after a setup change, stored answers render with their
  texts and are sent back), one `NewTradePage` test.
- **Checks run.** `./mvnw -B clean verify -Dmodule=journal` (327 unit and boundary tests, 146 integration tests with
  `ChecklistIT` 8, JaCoCo check passed), `spotless:apply` and `spotless:check`, `sh scripts/gen-api.sh`; frontend
  `format:check`, `lint`, `typecheck`, `test` (838 tests; 6 forum page tests timed out under the machine's parallel load
  and passed when their files were run again), `build` with `check-bundles.mjs`. All green.

Decisions taken in the build (closest to the documents):

- Deviation from §4 "grouped by `mistake_id`": the one query takes the latest 30 Closed trades as a sub-select
  (`ORDER BY closed_at DESC, id DESC LIMIT 30`) and joins each with its Mistakes that are not retired (at most 30 × 20
  rows); the counting (once per Trade), the ties and the limit of three are done by `ChecklistBuilder` in the domain, so
  the unit test with 32 Closed trades checks the rule itself. A Trade without a Mistake keeps its place among the 30.
- "Closed trades" are `status = 'CLOSED'`; equal `closed_at` are ordered by id. Mistakes are counted by
  `trade_mistakes.mistake_id`, which a merge already moves to the target (decision 21). Ties after the most recent use:
  the name case-insensitively, then exactly, then the id.
- Rule positions in `rule:<setupId>:<position>` count from 1; the item's text is the Rule, or `Avoid: <name>`.
- A malformed `setupId` is `400 MALFORMED_REQUEST`, as every malformed parameter of the platform.
- Frontend: the form keeps every answer while it is open; what is shown and sent is the "avoid" answers plus the Rule
  answers of the chosen Setup (`answersForSetup`), so switching the Setup drops the other Setup's Rule answers from the
  request and choosing it again brings them back. Changing an answer stores the item's current text; an unchanged
  stored answer keeps the text it was given.

Phase close: "Earlier answers" were kept on every save, so a plan re-opened many times could pass JRN-05's limit of 40
answers (`400`). `withAnswer` now cuts the answers at `MAX_ANSWERS` (40), the listed items' answers first, dropping the
last earlier answers (`schemas.test.ts`: "keeps the listed answers and cuts the earlier ones at the limit when the plan
holds too many").
