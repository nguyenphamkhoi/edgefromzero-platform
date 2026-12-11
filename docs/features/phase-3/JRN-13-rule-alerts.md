# JRN-13 — Rule alerts

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ identity facade, notification subscriber, frontend) |
| Status | Planned |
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

- [ ] Settings: N minutes after a losing trade (default 30), more than N trades a day (default 3); a trade opened inside a rule gets a flag and `journal.rule.breached` (in-app alert); alerts listed in analytics with their outcomes
- [ ] The check (decision 26) runs once, when a trade gets its entry: `POST /trades/{id}/open`, a trade created by hand as `OPEN` or `CLOSED`, a trade created by an import (in entry order, after the batch's inserts, so trades of the same batch count); an edit, an exit or an import update does not re-check (derived)
- [ ] `AFTER_LOSS`: the entry is less than N minutes after the `closed_at` of another of the member's trades (any account) whose net result is < 0 and that closed before the entry; `MAX_PER_DAY`: the trade is past the N-th entry of the same calendar day in the member's time zone (any account; planned and cancelled trades do not count); N = 0 turns the rule off; both can apply (derived)
- [ ] A breach adds the rule's name to `trades.rule_flags` and writes a `rule_alerts` row (rule, the limit at the time) in the same transaction as the entry; `journal.rule.breached` (v1) is written to the outbox only when the entry is less than 24 hours old by the `Clock` (an older imported trade is flagged silently) (derived)
- [ ] Event payload (decision 27): `alertId`, `userId`, `tradeId`, `rule`, `limit`; no money, instrument, price or text (derived)
- [ ] B notification: subscriber `notification.rule-alert` (inbox-checked) writes one `RULE_ALERT` notification for `userId` with the title "Rule alert: a trade within <limit> minutes after a loss" or "Rule alert: more than <limit> trades today" and the link `/journal/trades/<tradeId>`; a second delivery writes nothing (`notifications_source_uq`) (derived)
- [ ] B identity (decision 12): `identity.facade.MemberTimeZones.of(Set<UUID>)` → `Map<UUID, ZoneId>`, a profile without a zone and an unknown or deleted id → UTC, at most 500 ids, reads only; used here for the local day (derived)
- [ ] The alert list and summary use JRN-02's `TradeFilter` on the flagged trades; outcomes are the trade's current status, net result and R (a later exit changes them); deleting the trade deletes its alerts (cascade) (derived)
- [ ] Tests: domain rule check with hand-made trade timelines (boundaries at exactly N minutes and at local midnight in `Asia/Ho_Chi_Minh`), the outbox row written with the entry and not for an old import, the subscriber's double delivery, another member's alerts never listed, an Administrator's token gets an empty list of the member's alerts (derived)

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
