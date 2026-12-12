# JRN-10 — Analytics

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Done |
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

- [x] For a filter (accounts, dates, setup, instrument, tags): trade count, win rate, average win and loss in R, expectancy in R and money, profit factor, max drawdown (R and money) on the closed-trade curve, longest win and loss streaks; breakdowns by setup, by mistake (count, total R lost), by instrument, by weekday and hour (in the user's time zone); equity curve in R as an SVG chart; numbers match a fixture computed by hand
- [x] Input (decision 23): the `CLOSED` trades of JRN-02's `TradeFilter` (several `accountId` allowed), one projection query (no N+1), at most 20 000 trades (`400 ANALYTICS_TOO_MANY_TRADES`), ordered by `closed_at`, then id (derived)
- [x] Definitions (decision 23), computed by the pure domain class `TradeStatistics`: win net > 0, loss net < 0, breakeven neither; win rate = wins / (wins + losses), null when 0; average win and loss R and expectancy R over trades with R (`tradesWithoutR` counts the others); expectancy money = mean net; profit factor = Σ winning net / |Σ losing net|, null without losses; max drawdown = the largest fall from a running peak (starting at 0) of the cumulative net and, separately, cumulative R; streaks over consecutive wins or losses, breakevens breaking neither; `BigDecimal`, 4 decimals `HALF_UP` at the end only (derived)
- [x] Money figures only when every trade's account has the same currency; otherwise they are null and `mixedCurrencies` true (derived)
- [x] Breakdowns: by setup (no setup = its own row), by instrument, by weekday (Monday first) and hour (0–23) of the entry time in the member's time zone (`MemberTimeZones`, JRN-13), by mistake (trades that carry it, Σ `cost_r`; retired and merged shown by their current row) (derived)
- [x] `TradeStatisticsTest` holds a fixture of at least 12 trades with wins, losses, a breakeven, a trade without R, two currencies in a second case, partial exits, and every expected figure computed by hand in the test's comment table; an integration test loads the same fixture through the API and compares (derived)
- [x] (hand-over from JRN-13) the analytics page shows `RuleAlertsPanel` with the same filter (derived)
- [x] Another member's trades never enter the figures (test with two members); an Administrator's token sees only its own journal (derived)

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

Built in slices A (journal) and C (frontend). No migration, no event, no job.

- **A.** Package `journal.analytics`: `domain` (`ClosedTrade` with its `TradeMistake`s, `TradeStatistics.of(trades,
  zone)`: the pure computation of decision 23, exact `BigDecimal` rounded once to 4 decimals `HALF_UP`; `Breakdown`,
  `MistakeBreakdown`, `EquityPoint`), `application` (`AnalyticsQuery` port; `TradeAnalytics.getMyAnalytics(member,
  filter)` with `JOURNAL_USE`, the zone from `MemberTimeZones`; `TradeAnalytics.statisticsOf(owner, filter, zone)`, the
  one computation JRN-11 calls for an ISO week; `AnalyticsErrorCode.ANALYTICS_TOO_MANY_TRADES` `400`), `infrastructure`
  (`JdbcAnalyticsQuery`: one query, a CTE of the filter's `CLOSED` Trades on JRN-02's `TradeFilterSql` with account
  currency, Instrument and Setup, `LIMIT 20 001`, left-joined with `trade_mistakes` and `mistakes`, grouped back in
  Java), `api` (`AnalyticsController.getMyAnalytics`, `AnalyticsResponse` with `BreakdownRow`, `MistakeRow`,
  `EquityPointRow`; decimals as plain strings with 4 decimals; `private, no-store`).
- **C.** `shared/components/SvgChart` (`LineChart` with the exported `linePath`, `BarChart`, a screen-reader data
  table, `role="img"` with `<title>`); `features/journal/analytics/` (`api.ts` `useAnalytics`, `types.ts`, `format.ts`,
  `filter.ts`, `KpiTiles`, `BreakdownTable`, `MistakeTable`, `AnalyticsPage`) on `/journal/analytics` with the menu
  entry "Analytics" after "Trades". `TradeFilters` gains two optional props (`multipleAccounts` with `accountIds`,
  `withStatus`); the trade list is unchanged. `TradeFilter.accountId` may be an array. `RuleAlertsPanel` moved from
  `JournalHomePage` (which now links "See your analytics") to the analytics page with the page's filter.
- **Tests.** `TradeStatisticsTest` (7) on the shared `AnalyticsFixture` (12 Trades, the hand-computed table in its
  comment; a second case with two currencies, one without losses, an empty list, the zone moving weekdays and hours);
  `AnalyticsIT` (6) enters the same fixture through the API (partial exits, Setups, Mistakes with costs, a profile in
  `Asia/Ho_Chi_Minh`) and compares every figure; several accounts in two currencies; the filter; validation (`from`
  after `to`, unknown status, bad instant); `403` without `JOURNAL_USE`, `401` anonymous; another member's trades and an
  Administrator's token; 20 001 Trades inserted by one `generate_series` give `ANALYTICS_TOO_MANY_TRADES`, a narrower
  `to` gives 100. Frontend: `SvgChart.test.tsx`, `AnalyticsPage.test.tsx` (tiles, the curve's path, "—" and "Mixed
  currencies", empty, the error, repeated `accountId`), `JournalHomePage.test.tsx` (no panel, the link).
- **Checks run.** `./mvnw clean verify -Dmodule=journal` (397 unit and boundary tests, 190 integration tests; JaCoCo
  check passed), `spotless:check`; `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (158
  files, 870 tests), `build` with `check-bundles`. All green (`MistakesPage.test.tsx` failed once under parallel load and
  passed when run again).

Decisions taken in the build:

- The filter keeps its `status` parameter (one filter shape for every endpoint, decision 11); it is ANDed with `CLOSED`,
  so another status gives empty figures. The analytics page hides the status control.
- Too many Trades is detected by reading at most 20 001 in the same projection, not by a separate count.
- The Equity curve and the R drawdown use the Trades with an R-multiple only; a Trade without R adds a point to neither
  (it still moves the money curve).
- Breakdown rows by Setup and Instrument are ordered by trade count (largest first), then label; Mistakes by count, then
  total cost; weekday rows Monday first, hour rows 0–23, always 7 and 24 rows. A breakdown row's net result is null with
  mixed currencies, like the totals.
- Weekday and hour bars show the total R of each slot (0 for an empty slot).
- Axios now repeats an array parameter (`paramsSerializer: { indexes: null }` on `apiClient`), as Spring binds a `List`;
  no other request sent an array.

Deviations: none from the spec. The money tiles show 2 decimals and the R tiles 2 decimals on screen; the API keeps 4.
