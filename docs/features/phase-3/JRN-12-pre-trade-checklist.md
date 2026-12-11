# JRN-12 — Pre-trade checklist

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Planned |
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

- [ ] Built from the setup's rules plus "avoid <mistake>" items for the 3 most frequent mistakes of the last 30 closed trades; answered when planning a trade; answers stored with the trade
- [ ] Without `setupId` only the "avoid" items; a retired setup still gives its rules (the trade may already have it); another member's setup → `404` (derived)
- [ ] The 30 closed trades are the member's latest by `closed_at` over every account; mistakes are counted per trade once, by their current id (after merges), retired ones excluded; ties by the most recent use, then name; fewer than three mistakes give fewer items; no closed trade gives none (derived)
- [ ] (hand-over from JRN-05) answers `YES`, `NO` or `NA` are stored in `trade_checklist_answers` with the item's text at the time, so a later change of the setup or a merge does not change a trade's answers; a `NO` does not block anything (derived)
- [ ] Unit test of the item builder with a fixture of 32 closed trades; integration test of the endpoint with another member's setup → `404`, also for an Administrator's token (derived)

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
