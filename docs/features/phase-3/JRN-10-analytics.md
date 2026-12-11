# JRN-10 — Analytics

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Planned |
| Depends on | JRN-04, JRN-09, JRN-13 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-10 |

Slices: A journal · C frontend. Migration prefix `V2026121312` (no migration).

## 1. Goal

The member sees how their trading performs for any filter: win rate, average win and loss, expectancy, profit factor,
drawdowns, streaks, breakdowns by setup, mistake, instrument, weekday and hour, and an equity curve in R.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/analytics?<TradeFilter>` (`accountId` may repeat) | `JOURNAL_USE` | — | `200 {tradeCount, wins, losses, breakevens, winRate, avgWinR, avgLossR, expectancyR, expectancyMoney, netResult, currency, mixedCurrencies, profitFactor, maxDrawdownR, maxDrawdownMoney, longestWinStreak, longestLossStreak, tradesWithoutR, bySetup[], byMistake[], byInstrument[], byWeekday[7], byHour[24], equityCurveR:[{tradeId, closedAt, cumulativeR}]}` | `400 VALIDATION_FAILED`, `400 ANALYTICS_TOO_MANY_TRADES` |

A breakdown row is `{key, label, tradeCount, wins, losses, winRate, expectancyR, totalR, netResult}`; a `byMistake` row
is `{mistakeId, name, group, count, totalCostR}`. Ratios are decimal strings with 4 decimals, money with 4, null where
undefined. Method name: `getMyAnalytics`.

## 3. Rules and acceptance criteria

- [ ] For a filter (accounts, dates, setup, instrument, tags): trade count, win rate, average win and loss in R, expectancy in R and money, profit factor, max drawdown (R and money) on the closed-trade curve, longest win and loss streaks; breakdowns by setup, by mistake (count, total R lost), by instrument, by weekday and hour (in the user's time zone); equity curve in R as an SVG chart; numbers match a fixture computed by hand
- [ ] Input (decision 23): the `CLOSED` trades of JRN-02's `TradeFilter` (several `accountId` allowed), one projection query (no N+1), at most 20 000 trades (`400 ANALYTICS_TOO_MANY_TRADES`), ordered by `closed_at`, then id (derived)
- [ ] Definitions (decision 23), computed by the pure domain class `TradeStatistics`: win net > 0, loss net < 0, breakeven neither; win rate = wins / (wins + losses), null when 0; average win and loss R and expectancy R over trades with R (`tradesWithoutR` counts the others); expectancy money = mean net; profit factor = Σ winning net / |Σ losing net|, null without losses; max drawdown = the largest fall from a running peak (starting at 0) of the cumulative net and, separately, cumulative R; streaks over consecutive wins or losses, breakevens breaking neither; `BigDecimal`, 4 decimals `HALF_UP` at the end only (derived)
- [ ] Money figures only when every trade's account has the same currency; otherwise they are null and `mixedCurrencies` true (derived)
- [ ] Breakdowns: by setup (no setup = its own row), by instrument, by weekday (Monday first) and hour (0–23) of the entry time in the member's time zone (`MemberTimeZones`, JRN-13), by mistake (trades that carry it, Σ `cost_r`; retired and merged shown by their current row) (derived)
- [ ] `TradeStatisticsTest` holds a fixture of at least 12 trades with wins, losses, a breakeven, a trade without R, two currencies in a second case, partial exits, and every expected figure computed by hand in the test's comment table; an integration test loads the same fixture through the API and compares (derived)
- [ ] (hand-over from JRN-13) the analytics page shows `RuleAlertsPanel` with the same filter (derived)
- [ ] Another member's trades never enter the figures (test with two members); an Administrator's token sees only its own journal (derived)

## 4. Data and events

No table. Package `journal.analytics` (`TradeStatistics`, `Breakdown`, `EquityPoint` in domain; `AnalyticsQuery`
projection over `trades`, `trade_mistakes`, `mistakes`, `setups`, `instruments`, `trading_accounts`). No event.

## 5. Security

`JOURNAL_USE`; `user_id = :sub` in the projection. Not audited.

## 6. Frontend

Journal chunk: `/journal/analytics` with the trade filter bar (shared with the trade list, several accounts), KPI tiles
(trades, win rate, expectancy R and money, profit factor, drawdowns, streaks; money tiles show "mixed currencies" when
null), breakdown tables (setup, mistake, instrument) and weekday/hour bar charts, the equity curve in R, the
`RuleAlertsPanel`. New `shared/components/SvgChart` (`LineChart`, `BarChart`: plain SVG with axis labels, an accessible
`<title>` and a data table fallback for screen readers; decision 24). Menu entry "Analytics". Tests: tiles render from
the response, the line chart's path follows the points, null figures show "—".

## 7. Result
