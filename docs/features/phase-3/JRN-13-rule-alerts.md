# JRN-13 — Rule alerts

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ identity facade, notification subscriber, frontend) |
| Status | Done |
| Depends on | JRN-02, JRN-05 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-13 |

Slices: A journal · B identity · B2 notification · C frontend. Migration prefix `V2026121311`.

## 1. Goal

The member sets two discipline rules (a pause after a losing trade, a maximum number of trades a day); a trade entered
against a rule is flagged and the member gets an in-app alert; the alerts and how those trades turned out are listed.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/rule-alerts?<TradeFilter>&rule&page&size` | `JOURNAL_USE` | — | `200 {items:[{id, rule, limit, createdAt, trade:{id, symbol, direction, openedAt, status, netResult, currency, rMultiple}}], page, size, total}` newest first | `400 VALIDATION_FAILED` |
| GET | `/api/v1/journal/rule-alerts/summary?<TradeFilter>` | `JOURNAL_USE` | — | `200 [{rule, count, closedCount, wins, losses, totalR, netResult, currency}]` (`netResult` null with mixed currencies) | `400` |

Settings are JRN-05's `GET/PUT /api/v1/journal/settings` (`minutesAfterLoss`, `maxTradesPerDay`). `rule` is
`AFTER_LOSS` or `MAX_PER_DAY`. Method names: `listMyRuleAlerts`, `summariseMyRuleAlerts`.

## 3. Rules and acceptance criteria

- [x] Settings: N minutes after a losing trade (default 30), more than N trades a day (default 3); a trade opened inside a rule gets a flag and `journal.rule.breached` (in-app alert); alerts listed in analytics with their outcomes
- [x] The check (decision 26) runs once, when a trade gets its entry: `POST /trades/{id}/open`, a trade created by hand as `OPEN` or `CLOSED`, a trade created by an import (in entry order, after the batch's inserts, so trades of the same batch count); an edit, an exit or an import update does not re-check (derived)
- [x] `AFTER_LOSS`: the entry is less than N minutes after the `closed_at` of another of the member's trades (any account) whose net result is < 0 and that closed before the entry; `MAX_PER_DAY`: the trade is past the N-th entry of the same calendar day in the member's time zone (any account; planned and cancelled trades do not count); N = 0 turns the rule off; both can apply (derived)
- [x] A breach adds the rule's name to `trades.rule_flags` and writes a `rule_alerts` row (rule, the limit at the time) in the same transaction as the entry; `journal.rule.breached` (v1) is written to the outbox only when the entry is less than 24 hours old by the `Clock` (an older imported trade is flagged silently) (derived)
- [x] Event payload (decision 27): `alertId`, `userId`, `tradeId`, `rule`, `limit`; no money, instrument, price or text (derived)
- [x] B notification: subscriber `notification.rule-alert` (inbox-checked) writes one `RULE_ALERT` notification for `userId` with the title "Rule alert: a trade within <limit> minutes after a loss" or "Rule alert: more than <limit> trades today" and the link `/journal/trades/<tradeId>`; a second delivery writes nothing (`notifications_source_uq`) (derived)
- [x] B identity (decision 12): `identity.facade.MemberTimeZones.of(Set<UUID>)` → `Map<UUID, ZoneId>`, a profile without a zone and an unknown or deleted id → UTC, at most 500 ids, reads only; used here for the local day (derived)
- [x] The alert list and summary use JRN-02's `TradeFilter` on the flagged trades; outcomes are the trade's current status, net result and R (a later exit changes them); deleting the trade deletes its alerts (cascade) (derived)
- [x] Tests: domain rule check with hand-made trade timelines (boundaries at exactly N minutes and at local midnight in `Asia/Ho_Chi_Minh`), the outbox row written with the entry and not for an old import, the subscriber's double delivery, another member's alerts never listed, an Administrator's token gets an empty list of the member's alerts (derived)

## 4. Data and events

DATABASE §7 `rule_alerts` (S): `user_id`, `trade_id` (foreign key with `user_id`, `ON DELETE CASCADE`), `rule`,
`limit_value`; `rule_alerts_rule_chk`, `rule_alerts_trade_rule_uq` (`trade_id`, `rule`), index (`user_id`,
`created_at DESC`). `trades.rule_flags` (JSONB list, built by JRN-02) written here. Migration
`V202612131100__journal_rule_alerts.sql`. Package `journal.rule` (`RuleCheck` domain, `RuleAlerts` application, called
from the trade entry and the import). Event `journal.rule.breached` (v1), ARCHITECTURE §6.4. Identity:
`identity.facade.MemberTimeZones` + its JDBC implementation (new files only). Notification:
`notification.inapp.infrastructure.RuleAlertSubscriber`, titles in `NotificationTitle`.

## 5. Security

`JOURNAL_USE`; `user_id = :sub`. The event and the notification carry no journal content beyond the rule and its limit
(B7). The time-zone facade returns zones only. Not audited.

## 6. Frontend

Journal chunk: `/journal/settings` explains both rules (fields built by JRN-05); a flag badge per rule on the trade list
and the trade page ("Within 30 min after a loss", "Trade 4 of the day"); `RuleAlertsPanel` (summary per rule and the
list with outcomes, using the trade filter) placed on `/journal` home until JRN-10 mounts it on `/journal/analytics`
(hand-over to JRN-10). The bell shows `RULE_ALERT` like other notifications (no change). Tests: badges render from
`ruleFlags`, the panel shows outcomes.

## 7. Result

Built in slices A (journal), B (identity), B2 (notification) and C (frontend).

- **A.** Migration `V202612131100__journal_rule_alerts.sql` (`rule_alerts` with `id`, `created_at`,
  `rule_alerts_trade_fk` cascading with the Trade, `rule_alerts_rule_chk`, `rule_alerts_limit_chk`,
  `rule_alerts_trade_rule_uq`, `rule_alerts_user_created_idx`). Package `journal.rule`: `domain` (`Rule`, `RuleCheck`:
  the pure check with the windows to read), `application` (`RuleAlerts`, the `TradeEntryHook` JRN-02 and JRN-03 already
  call in the entry's transaction; `MyRuleAlerts` with `listMyRuleAlerts` and `summariseMyRuleAlerts`; `RuleAlertStore`,
  `RuleBreached`, `RuleAlertExport`, `RuleAlertErasure`), `infrastructure` (`JdbcRuleAlertStore` on JRN-02's
  `TradeFilterSql`), `api` (`RuleAlertController`). `TradeService.createTrade` and `openTrade` answer the Trade read
  again after the hooks, so the response carries the new flags; `TradeListItem` gains `ruleFlags` (the flag column).
  `JournalDataExporter` adds `"ruleAlerts"`; `JournalAccountDeletion` erases them before the Trades.
- **B.** `identity.facade.MemberTimeZones` and `identity.directory.infrastructure.JdbcMemberTimeZones` (new files only).
- **B2.** `notification.inapp.infrastructure.RuleAlertSubscriber` (`notification.rule-alert`), the two titles in
  `NotificationTitle.ruleAlert`.
- **C.** `features/journal/rules/` (`api.ts`, `types.ts`, `RuleFlagBadges`, `RuleAlertsPanel` with a `filter` prop for
  JRN-10); badges in the trade list's "Rule alerts" column and next to the status on `/journal/trades/:id`; the panel on
  `/journal`; the rules explained on `/journal/settings`.
- **Checks run.** `./mvnw clean verify -Dmodule=journal` (339 unit and boundary tests, 150 integration tests with
  `RuleAlertsIT` 12; JaCoCo check passed), `-Dmodule=notification` (272 + 151, with `RuleAlertSubscriberTest` and
  `RuleAlertSubscriberIT`), `-Dmodule=identity` (with `MemberTimeZonesIT` and the data export test), `-Dmodule=app`,
  `spotless:check`; `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`, `build` with
  `check-bundles.mjs`. All green (three forum page test files failed under the parallel load of the other worktrees'
  builds and passed when run again alone).

Decisions taken in the build:

- Both windows are strict as written: `AFTER_LOSS` needs the losing Trade's `closed_at` strictly before the entry and
  less than N minutes before it (exactly N minutes, or a close at the entry's instant, is no breach). `MAX_PER_DAY`
  orders the day's entries by `opened_at`, then by id, so of two entries at the same instant the earlier-created one
  (UUID v7) counts first; a Trade entered later with an earlier entry time is counted for the Trades checked after it
  only (no re-check, decision 26).
- The check reads the settings first and stops when both limits are 0; the time-zone facade is asked only when
  `MAX_PER_DAY` is on.
- The flag is written with the alert row (`insert` adds the name to `rule_flags` once); it does not raise the Trade's
  `version`, so an open edit form stays valid. A second check of the same Trade and rule writes nothing and publishes
  nothing (`rule_alerts_trade_rule_uq`).
- "Less than 24 hours old" is `openedAt > now − 24 h` by the `Clock`: an entry exactly 24 hours old is silent; a future
  entry time counts as recent.
- The summary answers both rules always (a rule without alerts with zeros); `totalR` is null when no closed Trade has an
  R; `netResult` and `currency` are null when no alerted Trade is closed or their accounts use more than one currency.
  The list is newest alert first (`created_at`, then id).
- Deviation: the flag badges read "After a loss" and "Over the daily limit" (with a title explaining the rule), not
  "Within 30 min after a loss" / "Trade 4 of the day": `trades.rule_flags` holds the rule names only (gap 12), so the
  trade list and page have no limit or position to show; `RuleAlertsPanel` shows the limit ("Within 30 min after a
  loss", "More than 3 trades that day").
- Fixed on the way: `DataExportIT` (identity) still expected the journal section of JRN-05; it now lists every part up
  to `ruleAlerts` (JRN-03, JRN-06 and JRN-09 had not run the identity module).

Phase close: the end-to-end run showed "Rule alert: more than 1 trades today" for a limit of 1. `NotificationTitle.ruleAlert`
now uses the singular for a limit of 1 ("more than 1 trade today", "within 1 minute after a loss"); test
`NotificationValuesTest.ruleAlert_limitOfOne_usesTheSingular` (`./mvnw clean verify -Dmodule=notification`: 276 unit and
158 integration tests, green).
