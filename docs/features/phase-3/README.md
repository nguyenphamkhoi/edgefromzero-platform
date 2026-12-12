# Phase 3 — Trading journal

| | |
|---|---|
| Status | Done |
| Mode | Lite ([features/README.md](../README.md) §7) |
| Modules | journal (all of it); identity (`MemberTimeZones` facade), forum ("Trade reviews" category, shared-trade threads), notification (rule alerts, weekly-review reminders), content (`PostDirectory` read only); frontend (`journal` route group); deploy (`CHART_READER`) |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3 |
| Goal | The private journal, from trade entry to weekly review: import an MT5 demo report, add the plan, screenshots (pasted) and review of a trade, see expectancy by setup and the cost of each mistake, get a rule alert, write the weekly review, share one trade anonymised to the forum |

## 1. Scope

Delivers the whole journal module: Trading accounts and Instruments, Trades by hand with partial Exits and computed
results, the MT5 report import with undo, Setups, the Plan (reason for the trade), Screenshots with the local chart
reader, the Review, the Mistake taxonomy, Analytics with an SVG equity curve, the Weekly review and its job, the
Pre-trade checklist, Rule alerts, the CSV export and the Shared trade (anonymised forum thread). Every journal endpoint is
the owner's only (`user_id = sub`, another account's row answers `404`); no admin endpoint, facade method or dashboard
figure reads journal rows ([ADR 0024](../../adr/0024-mt5-report-import-and-journal-privacy.md)).

Left to later: the Later rows JRN-16 (calendar heatmap), JRN-17 (import of the trading repository's journal), JRN-18
(vision AI reader, A5), JRN-19 (TradingView image import); a chart library (A3: the charts are hand-written SVG); partial
exits from MT5's "Deals" table (decision 13: one exit per position); the admin dashboard's journal storage figure (ADR
0024 allows the number; no feature asks for it). Going live needs the owner's items of Phases 1 and 2; the phase is
complete without them.

## 2. Order of work

Every feature runs on `feat/phase-3/build` (built in a worktree branch `feat/<ID>-<name>`, squash-merged, §10).

| # | Feature | Spec | Depends on | Branch | Status |
|---|---|---|---|---|---|
| 1 | JRN-01 Accounts and instruments | [JRN-01](JRN-01-accounts-and-instruments.md) | — | `feat/phase-3/build` | Done |
| 2 | JRN-04 Setups | [JRN-04](JRN-04-setups.md) | — (C after JRN-01's merge) | `feat/phase-3/build` | Done |
| 3 | JRN-02 Trades by hand | [JRN-02](JRN-02-trades-by-hand.md) | JRN-01, JRN-04 | `feat/phase-3/build` | Done |
| 4 | JRN-03 MT5 report import | [JRN-03](JRN-03-mt5-report-import.md) | JRN-02 | `feat/phase-3/build` | Done |
| 5 | JRN-05 Reason for the trade | [JRN-05](JRN-05-reason-for-the-trade.md) | JRN-02, JRN-04 | `feat/phase-3/build` | Done |
| 6 | JRN-06 Screenshots | [JRN-06](JRN-06-screenshots.md) | JRN-02 | `feat/phase-3/build` | Done |
| 7 | JRN-09 Mistake taxonomy | [JRN-09](JRN-09-mistake-taxonomy.md) | JRN-02 | `feat/phase-3/build` | Done |
| 8 | JRN-07 Chart image reading | [JRN-07](JRN-07-chart-image-reading.md) | JRN-06, JRN-05 | `feat/phase-3/build` | Done |
| 9 | JRN-08 Review after the trade | [JRN-08](JRN-08-review-after-the-trade.md) | JRN-06, JRN-09 | `feat/phase-3/build` | Done |
| 10 | JRN-12 Pre-trade checklist | [JRN-12](JRN-12-pre-trade-checklist.md) | JRN-04, JRN-05, JRN-09 | `feat/phase-3/build` | Done |
| 11 | JRN-13 Rule alerts | [JRN-13](JRN-13-rule-alerts.md) | JRN-02, JRN-05 | `feat/phase-3/build` | Done |
| 12 | JRN-10 Analytics | [JRN-10](JRN-10-analytics.md) | JRN-04, JRN-09, JRN-13 | `feat/phase-3/build` | Done |
| 13 | JRN-14 CSV export | [JRN-14](JRN-14-csv-export.md) | JRN-05, JRN-08 | `feat/phase-3/build` | Done |
| 14 | JRN-15 Share a trade anonymised | [JRN-15](JRN-15-share-a-trade-anonymised.md) | JRN-05, JRN-06, JRN-08 | `feat/phase-3/build` | Done |
| 15 | JRN-11 Weekly review | [JRN-11](JRN-11-weekly-review.md) | JRN-10 | `feat/phase-3/build` | Done |

Why this order:

- JRN-01 builds the module's skeleton the others extend: the `journal` route group and `JournalLayout`, the data
  exporter and the `journal.account-deletion` subscriber (decisions 32, 33).
- JRN-04 before JRN-02: `trades.setup_id` gets its foreign key at creation (decision 4); JRN-02 owns "a trade has at most
  one setup" (hand-over from JRN-04).
- JRN-02 alone in wave 2: every later feature hangs off `journal.trades`.
- JRN-09 in wave 3 (not wave 1): its per-trade part (`trade_mistakes`, cost in R) needs `trades`, so the whole feature
  is built at once and JRN-08 (wave 4) only places it in the review form.
- JRN-12 after JRN-09: "avoid <mistake>" items count `trade_mistakes`; after JRN-05: the answers are stored with the plan.
- JRN-13 before JRN-10: JRN-13 builds the alert list and its outcomes; JRN-10 mounts them on the analytics page
  (hand-over). JRN-13 also builds `identity.facade.MemberTimeZones` (first user, decision 12).
- JRN-14 and JRN-15 after JRN-08: the export carries every field, the share chooses lessons from the review.
- JRN-11 last: its figures are JRN-10's computation for one ISO week.

### Waves

At most 5 features at once, each in its own worktree (§10). Every dependency sits in an earlier wave; within a wave the
features are independent. Merge in the order listed.

| Wave | Features | Shared files the merges will meet |
|---|---|---|
| 1 | JRN-01, JRN-04 | `app/groups/journal.tsx`, `JournalLayout` menu, `router.tsx` and `lazyGroups.ts` (JRN-01 creates them; JRN-04 merges the phase branch into its worktree before its C slice, decision 33); `JournalDataExporter` and `JournalAccountDeletion` (both); `errorMessages.ts`; `application.yml` `platform.journal` |
| 2 | JRN-02 | — |
| 3 | JRN-03, JRN-05, JRN-06, JRN-09 | trade aggregate and `TradeStore` (JRN-03 upsert by position id, JRN-05 the require-plan check on opening); `TradePage` tabs (JRN-05 plan, JRN-06 images); `JournalLayout` menu (JRN-03 imports, JRN-05 settings, JRN-09 mistakes); exporter and deletion (all four); `errorMessages.ts` |
| 4 | JRN-07, JRN-08, JRN-12, JRN-13 | the trade form and `PlanForm` (JRN-07 read from image, JRN-12 checklist); `TradePage` (JRN-08 review tab, JRN-13 rule flags); trade list (JRN-08 "to review", JRN-13 flag column); trade entry in `TradeService` (JRN-13 rule check); notification `NotificationTitle` (JRN-13 B); `application.yml`, `deploy/prod/compose.prod.yml`, `.env.example` (JRN-07 `CHART_READER`) |
| 5 | JRN-10, JRN-14, JRN-15 | `TradeFilter` (JRN-10, JRN-14 reuse JRN-02's); trade list toolbar (JRN-14 export) and `TradePage` actions (JRN-15 share); `JournalLayout` menu (JRN-10 analytics, JRN-15 shares); exporter and deletion (JRN-15) |
| 6 | JRN-11 | notification subscribers (B); `application.yml` job cron |

`api.ts` is never merged by hand: regenerated after each merge (`sh scripts/gen-api.sh`). `errorMessages.ts` is typed
(`Record<ErrorCodeValue, string>`), so a lost or doubled line fails `typecheck`. `SecurityConfig` needs no change
(`/api/v1/journal/**` is authenticated like every other path).

### Slices and hand-overs

Slices: A = journal backend, B = a second module, C = frontend, D = deploy files. Migration prefix: the feature's files
are `V<prefix>00__…`, `V<prefix>01__…` in each module folder it touches (unique per feature, increasing by wave, after
Phase 2's last prefix `V2026121221`). "dn" = decision n of §3. A `(hand-over from X)` line is an acceptance criterion
with a test in the receiving spec.

- **JRN-01** `V2026121301` · A journal: `trading_accounts`, `instruments` (seeded per member on first use, d6), CRUD,
  archive, delete only when unused (d34); `JournalDataExporter` filled, subscriber `journal.account-deletion` on
  `identity.user.deleted` (d32) · C: `journal` lazy group, `JournalLayout`, `/journal`, `/journal/accounts`,
  `/journal/instruments`, "Journal" link for `JOURNAL_USE` (d33). Gives: (to every later feature) the exporter and the
  deletion to extend; (to JRN-03) `login_number_hash`.
- **JRN-04** `V2026121302` · A journal: `setups` (rules, confluences, timeframes, active), CRUD · C: `/journal/setups`
  with an ordered rule editor. Gives: (to JRN-02) the trade's one setup; (to JRN-05) confluences; (to JRN-12) rules.
- **JRN-02** `V2026121303` · A journal: `trades` (every column, d4, d7), `trade_exits`, `trade_tags`; create, edit,
  open, exits, cancel, delete; computed results (d8, d9); `TradeFilter` (d11) · C: `/journal/trades` (filters),
  `/journal/trades/new`, `/journal/trades/:id` (plan vs execution, exits editor). (hand-over from JRN-04) at most one
  setup per trade, a retired setup refused on a new trade. Gives: `TradeFilter`, `TradeEntered` hook for JRN-13.
- **JRN-03** `V2026121304` · A journal: `import_batches`, MT5 HTML (jsoup) and CSV reader, dry run, upsert by position
  id (`trades_account_position_uq`), login check (d14), undo (d15) · C: import dialog on the account page,
  `/journal/imports`.
- **JRN-05** `V2026121305` · A journal: `trade_plans`, `trade_checklist_answers`, `rule_settings` (all three settings,
  d16); plan GET/PUT; require-plan check on opening · C: plan tab and `PlanForm`, `/journal/settings`.
- **JRN-06** `V2026121306` · A journal: `trade_images`, `storage_usage`, upload (OPS-06 `ImageProcessor`), paste,
  TradingView link, private serving, quota (d19) · C: images panel with paste and drop, blob loading, usage meter.
- **JRN-09** `V2026121307` · A journal: `mistakes` (defaults per member, d6), `trade_mistakes` with `cost_r`, CRUD,
  merge, retire (d21), `PUT /trades/{id}/mistakes` · C: `/journal/mistakes`, `TradeMistakesField`.
- **JRN-07** `V2026121308` (no migration expected) · A journal: `ChartImageReader` port, `TesseractChartImageReader`,
  `NoChartImageReader`, `ChartTextParser` (ADR 0019, d20) · D: `CHART_READER` in `compose.prod.yml` (`tesseract`),
  `.env.example`, LOCAL_DEVELOPMENT · C: "Read from image" with confirm marks in the trade and plan forms.
- **JRN-08** `V2026121309` · A journal: `trade_reviews`, review GET/PUT (mistakes through JRN-09's `TradeMistakes`),
  "to review" filter, lesson post through `content.facade.PostDirectory` (d22) · C: review tab, entry and exit images
  side by side, "To review" on `/journal`. (hand-over from JRN-09) mistakes with cost in the review form.
- **JRN-12** `V2026121310` (no migration) · A journal: `GET /checklist` from the setup's rules and the 3 most frequent
  mistakes of the last 30 closed trades · C: checklist in `PlanForm`, answers saved with the plan. (hand-over from
  JRN-05) `trade_checklist_answers`.
- **JRN-13** `V2026121311` · A journal: `rule_alerts`, rule check on every new entry (d26), `trades.rule_flags`,
  `journal.rule.breached` (d27), alert list and per-rule summary · B identity: `MemberTimeZones` (d12) · B2
  notification: subscriber `notification.rule-alert` → `RULE_ALERT` · C: rule fields effective on `/journal/settings`,
  flag badges, `RuleAlertsPanel` component. Gives: (to JRN-10) the panel and the summary endpoint.
- **JRN-10** `V2026121312` (no migration) · A journal: `GET /analytics` from `TradeStatistics` (d23) · C:
  `/journal/analytics` with filters, tiles, breakdown tables, `shared/components/SvgChart` (d24). (hand-over from JRN-13)
  `RuleAlertsPanel` on the page.
- **JRN-14** `V2026121313` (no migration) · A journal: `GET /trades/export` CSV (d31) · C: "Export CSV" on the trade
  list (blob download).
- **JRN-15** `V2026121314` · A journal: `shared_trades`, preview and share (rendered post, d28, d29), unshare,
  `journal.facade.SharedTradeView`, `journal.trade.shared` / `journal.trade.unshared`, audit (d30), public image copies;
  the account deletion unshares first · B forum: migration seeding "Trade reviews" and `shared_trade_threads`, subscriber
  `forum.shared-trade`, `forum.facade.SharedTradeThreads` · C: share dialog with the exact preview, `/journal/shares`.
- **JRN-11** `V2026121315` · A journal: `weekly_reviews`, job `journal.weekly-review` (hourly, d25),
  `journal.weekly-review.due`, CRUD and recompute · B notification: subscriber `notification.weekly-review-due` →
  `WEEKLY_REVIEW_DUE` · C: `/journal/reviews`, `/journal/reviews/:isoWeek`.

## 3. Decisions

| # | Question | Options | Decision (taken) and reason | Recorded in |
|---|---|---|---|---|
| 1 | Parallel work and migration versions | Serial; waves | Waves of ≤ 5 in worktrees, squash-merged in listed order; one prefix per feature from `V2026121301` up, after Phase 2's last (`V2026121221`): an `ALTER` always sorts after its `CREATE`, also in the forum schema | §2 Waves, §10 |
| 2 | Phase 2 is not `Done` yet | Wait; plan and build on a branch from `feat/phase-2/build` | Build on `feat/phase-3/build` (from `feat/phase-2/build`): the owner asked to start now. Merge `origin/feat/phase-2/build` (or `main` once Phase 2 merged) into the phase branch before each wave starts; the close merges into `main` only after Phase 2 is `Done` and merged | §10 |
| 3 | Where the owner check lives | `user_id` on top-level tables only; on every table | `user_id` on every journal table (DATABASE §7 already says so); a child row has a composite foreign key `(trade_id, user_id)` → `trades (id, user_id)`, so it can never point at another member's trade, and every statement filters `user_id = :sub`. An id of another member answers the `404` of its kind | DATABASE §7; every spec |
| 4 | Tables built over several features | Each adds its columns; creator creates all | The feature that creates a table creates every column of DATABASE §7 (Phase 2 decision 3); a later feature adds only constraints and foreign keys (`ALTER`), e.g. JRN-03's `trades_import_batch_fk` | Specs §4 |
| 5 | Persistence and code style | JPA entities; JDBC stores | `Jdbc<Name>Store` over `JdbcTemplate` with aggregates in `domain`, as the Phase 2 modules do; one `ErrorCode` enum per feature package; controller methods named for the use case (`listMyTrades`) | Specs |
| 6 | Seed lists (Instruments, default Mistakes) | Shared rows with `user_id NULL`; copies per member | Copied into the member's own rows on first use (`INSERT … ON CONFLICT DO NOTHING`, idempotent): every row is the owner's, so edit, retire and merge need no special case and the privacy filter has no exception | JRN-01, JRN-09 |
| 7 | Where planned entry, SL, TP and size live | `trade_plans`; `trades` | Columns `planned_entry`, `planned_sl`, `planned_tp`, `planned_size` of `trades` (JRN-02 shows plan vs execution without JRN-05); `trade_plans` keeps the reasoning only. `trades.timeframe` (optional, the setup timeframes' list) is added for the shared projection (ADR 0024) | JRN-02, DATABASE §7 |
| 8 | Result arithmetic | Price-based R; money-based R | Exit result = signed price move / tick size × tick value × exit size (tick value in the account currency, editable; approximate for cross pairs); an imported exit keeps the report's profit. Net = gross + commission + swap. Initial risk = \|entry − initial SL\| / tick size × tick value × size. **R = Σ (signed move × exit size) / (\|entry − initial SL\| × size)**, 4 decimals `HALF_UP`, null without initial SL or when it equals the entry: exact from prices, no currency conversion, the same for imported and manual trades | JRN-02, GLOSSARY |
| 9 | When a trade is closed | A close action; derived from exits | Derived: the exits' sizes sum to the size → `CLOSED`, `closed_at` = the last exit; fewer → `OPEN`; more → `409 TRADE_EXITS_INVALID`. `CLOSED` → `OPEN` is refused (`409 TRADE_TRANSITION_INVALID`); corrections of a closed trade keep it closed. `CANCELLED` only from `PLANNED` | JRN-02 |
| 10 | Tags for the analytics filter | No tags; a tags table | `trade_tags (user_id, trade_id, tag)`: lower-case `[a-z0-9-]` 1–30, at most 10 per trade, set with the trade | JRN-02, DATABASE §7 |
| 11 | One filter for list, analytics, export, weekly review | One per feature; one shared | `TradeFilter` (accounts, instrument, setup, status, tag, `from`/`to`) built by JRN-02; `from`/`to` are instants the SPA computes from calendar days in the profile's time zone, applied to the entry time (`opened_at`, a planned trade's `created_at`); analytics takes the `CLOSED` trades among them, the export every matching trade; the server needs the zone only for weekday and hour, the local day of a rule and the ISO week (decision 12) | JRN-02, JRN-10, JRN-11, JRN-14 |
| 12 | The member's time zone in the backend | Client sends `tz`; journal copy; identity facade | New facade `identity.facade.MemberTimeZones.of(Set<UUID>)` → `ZoneId` (no profile value → UTC), a new file so it does not touch `MemberDirectory` (still edited by Phase 2); built by JRN-13 (first user), used by JRN-10, JRN-11, JRN-14 | JRN-13, ARCHITECTURE §6.1 |
| 13 | MT5 import mechanics | Stored upload between dry run and import; two calls | Two calls with the same file: `dryRun=true` stores nothing. Only the closed positions of the "Positions" table; columns by English header name (the first `Time`/`Price` are the open, the second the close); `buy`/`sell` only; instrument matched by symbol (case-insensitive), an unknown symbol refuses the row; one exit per position (report profit as its result); the report's `S / L`, `T / P` fill `final_sl`/`final_tp` and initial SL/TP stay empty (the report holds the last values), so R stays null until the owner enters the initial SL. CSV by the same headers (aliases `Open Time`, `Close Time`, `Open Price`, `Close Price`, `Position ID`, `Stop Loss`, `Take Profit`), delimiter `,` `;` or tab read from the header line. At most 5 MB and 5 000 rows | JRN-03 |
| 14 | "Another account's login number" | Store the number; store a hash | The first import stores the SHA-256 hex of the report's login (`login_number_hash`, never the number); a later report with another login → `409 IMPORT_ACCOUNT_MISMATCH` unless `confirmAccount=true` (the hash is not replaced); a report without a login line passes | JRN-03 |
| 15 | What undo removes | Created trades; also reverts updates | Deletes the trades the batch created with every child row and their image files (after the commit); updates of existing trades stay; `undone_at` set, a second undo `409 IMPORT_ALREADY_UNDONE`; the confirmation shows how many of them have a plan, review or images | JRN-03 |
| 16 | "Require plan" and the settings | Per account; per member | One `rule_settings` row per member (absent = defaults: `require_plan` false, 30 minutes, 3 trades), built by JRN-05 with all three columns and `GET/PUT /api/v1/journal/settings`. A complete plan = thesis, invalidation and confidence; checked when a `PLANNED` trade opens and when a trade is created by hand as `OPEN` (`409 TRADE_PLAN_REQUIRED`); imports and trades entered as `CLOSED` are exempt | JRN-05 |
| 17 | Emotion values | Free text; a fixed list | Fixed list `CALM`, `CONFIDENT`, `FOCUSED`, `ANXIOUS`, `FEARFUL`, `GREEDY`, `FOMO`, `FRUSTRATED`, `BORED`, `TIRED`, `EXCITED`, several at once, one intensity 1–5; the same list after the trade | JRN-05, JRN-08 |
| 18 | "Confluences (list from the setup …)" | Rules double as confluences; own list | `setups.confluences` (≤ 20 suggestions); a plan picks from them and adds free items (≤ 20 in all, 1–100 characters) | JRN-04, JRN-05 |
| 19 | Screenshots: storage, quota, serving | — | Re-encoded through `ImageProcessor` to `private/journal/<yyyy>/<uuid>.<png or jpg>`; quota `quota.journalImageMb` (500) enforced by one conditional `UPDATE storage_usage … WHERE bytes + :n <= :limit` in the upload's transaction (safe under concurrency); ≤ 20 images per trade; `GET …/images/{id}/content` with `Cache-Control: private, no-store`; the SPA loads private images as blobs through the API client (the bearer token is in memory, an `<img src>` cannot carry it). A TradingView link (`https://www.tradingview.com/x/<id>/`, `www.` optional) is stored and shown as a link, never fetched or embedded | JRN-06 |
| 20 | Chart reader configuration | ADR 0019 | `CHART_READER` = `tesseract` or `none` (`platform.journal.chart-reader`): `none` by default (local), `tesseract` in `compose.prod.yml`; `tesseract` missing on the path → `NoChartImageReader` with a warning at start. A reader not free within 5 s → `429 CHART_READER_BUSY` with `Retry-After: 5`; `GET /chart-reader` tells the SPA whether to enable the button | JRN-07, ADR 0019 |
| 21 | Mistake merge and retire | — | Merge moves the source's `trade_mistakes` rows to the target (both on one trade → one row, costs added) and retires the source with `merged_into_id`; the target must be the member's own, active and different; a retired mistake stays on old trades and cannot be added anew (`409 MISTAKE_RETIRED`); defaults retire like custom ones (d6) | JRN-09 |
| 22 | "To review" and the lesson link | — | "To review" = `CLOSED` without a `trade_reviews` row (`toReview=true` on the list, count on `/journal`); the review is only for a closed trade (`409 TRADE_NOT_CLOSED`); the lesson post is picked from the public search and checked and shown through `content.facade.PostDirectory.findPublishedByIds` (one call per page); a post no longer published shows "no longer published" | JRN-08 |
| 23 | Analytics computation | SQL aggregates; one projection + Java | One projection query of the filter's closed trades (≤ 20 000, else `400 ANALYTICS_TOO_MANY_TRADES`), computed by the pure domain class `TradeStatistics`, testable against a hand-computed fixture. Win = net > 0, loss < 0, breakeven neither (excluded from the win rate). Expectancy in R over trades with R; money figures only when every trade shares one currency (else null and `mixedCurrencies: true`); profit factor null without losses; drawdowns peak-to-trough of the cumulative net and cumulative R in `closed_at` order, starting from 0; weekday and hour by entry time in the member's time zone | JRN-10 |
| 24 | Charts | A library (A3); SVG by hand | Small SVG components in `shared/components/SvgChart` (ARCHITECTURE §8); A3 stays a question | JRN-10 |
| 25 | When the weekly review is created | Monday 06:00 UTC for all; per time zone | Job `journal.weekly-review` hourly (`platform.journal.weekly-review-cron`); it creates the previous ISO week's review for each member whose local time has passed Monday 06:00 and who has a closed trade entered that week; unique (`user_id`, `iso_week`) makes it idempotent; figures are a snapshot, "Recompute" refreshes them until completed; the owner may create a past week's review by hand. Replaces ARCHITECTURE §11's "Monday 06:00 UTC" | JRN-11, ARCHITECTURE §11 |
| 26 | When rules are checked | On open only; every new entry | Once, when a trade gets its entry (opened by hand, created as `OPEN`/`CLOSED`, created by an import), against the owner's trades on every account: `AFTER_LOSS` = entry less than N minutes after the close of a trade with net < 0; `MAX_PER_DAY` = more than N entries that local day. The flag (`rule_flags`) and a `rule_alerts` row are written always; `journal.rule.breached` only when the entry is less than 24 hours old (an old imported trade is flagged silently). A setting of 0 turns its rule off; a later edit does not re-check; an import checks its trades in entry order | JRN-13 |
| 27 | What journal events carry | — | Ids, the rule and its limit, or the ISO week; never money, prices, sizes, instruments or text (ADR 0024, B7); the notification module writes fixed titles | ARCHITECTURE §6.4 |
| 28 | How a shared trade becomes a thread | Forum renders from fields; journal renders, forum posts as-is | [ADR 0032](../../adr/0032-a-shared-trade-is-rendered-by-the-journal-and-posted-as-is.md): the journal renders title and sanitized HTML at share time and stores them (the preview is that exact post); `forum.shared-trade` posts it unchanged as the owner in the System category "Trade reviews" (seeded, Staff-start, not Q&A), outside trust-level limits; unshare hides the thread and deletes the public image copies; a re-share is a new Shared trade and thread; the account deletion unshares first | JRN-15 |
| 29 | What the shared post may hold | — | Instrument symbol, direction, the trade's timeframe, setup name, entry and exit day (member's time zone), R-multiple, and the owner's ticked texts (thesis, confluences, higher-timeframe context, invalidation, what went well, lesson) and images (≤ 6, copied re-encoded to `public/journal/…`). Never money, sizes, prices, SL/TP, account names or numbers, mistakes or costs. Free text is posted as written; the preview says so | JRN-15 |
| 30 | Audit in a private module | Audit everything; nothing; public effects | Only actions with a public effect: `trade.shared`, `trade.unshared` as `journal.audit.recorded` (actor the owner, target `shared-trade`/id, `after {threadNumber}` when known, no journal content) | JRN-15, ARCHITECTURE §6.4 |
| 31 | CSV export format | — | RFC 4180, UTF-8 with a BOM (spreadsheets read accents), one row per trade, every field of trade, plan, review, mistakes (`name (cost R)` joined by `; `), tags, setup and account names, image count; times ISO-8601 with the member's offset; formula guard on every cell; at most 20 000 rows (`400 EXPORT_TOO_LARGE`) | JRN-14 |
| 32 | Data export and account deletion | — | `JournalDataExporter` and `journal.account-deletion` (on `identity.user.deleted`) built by JRN-01; each later feature adds its tables (Phase 2 decision 33); the deletion removes every row by `user_id` and the files after the commit; JRN-15 makes it unshare first | JRN-01, ADR 0027, 0029 |
| 33 | Journal frontend | Pages in the account group; own group | Lazy group `journal` (ARCHITECTURE §8) with `JournalLayout` (side menu) at `/journal/**`, gated by `<Can perm="JOURNAL_USE">`; a "Journal" link in the header for members; never imported by the public chunk (`check-bundles.mjs` already checks it) | JRN-01 |
| 34 | Deleting things in use | Cascade; refuse | An account, instrument or setup with trades cannot be deleted (`409 ACCOUNT_IN_USE`, `INSTRUMENT_IN_USE`, `SETUP_IN_USE`, from the foreign key by its name); archive the account, retire the setup instead | JRN-01, JRN-04 |
| 35 | Times in the journal | — | Stored as `TIMESTAMPTZ` UTC, sent as ISO instants; the SPA shows and takes them in the profile's time zone (`/api/v1/me`); the import converts server time with the account's offset | Every spec |

## 4. Gaps and conflicts in the documents

1. DATABASE §7 says every table carries `user_id`, yet lists child tables without it. Fixed: `user_id` on every table,
   composite foreign keys (decision 3).
2. DATABASE §7 put planned entry/SL/TP/size in `trade_plans`, but JRN-02 shows plan vs execution without JRN-05. Fixed:
   on `trades` (decision 7); `trades.timeframe` added for the shared projection (ADR 0024 lists a timeframe).
3. JRN-10 filters by tags; no table held them. Fixed: `trade_tags` (decision 10).
4. `mistakes.user_id` NULL for defaults conflicts with per-member retire and merge. Fixed: per-member copies (decision 6),
   `seed_key` marks a default.
5. JRN-05's "confluences (list from the setup …)": setups had no such list. Fixed: `setups.confluences` (decision 18).
6. ARCHITECTURE §11 ran the weekly review at Monday 06:00 UTC for everyone, which is Sunday evening west of UTC. Fixed:
   hourly, per member's time zone (decision 25).
7. ARCHITECTURE §6.4 journal rows had no version, payload or subscriber name, and nothing hid a thread on unshare. Fixed:
   rows written (decisions 27, 28), `journal.trade.unshared` added.
8. The `identity.user.deleted` row named "journal (Phase 3)". Fixed: `journal.account-deletion` (decision 32).
9. `MemberDirectory` has no time zone; JRN-10, JRN-11 and JRN-13 need it. Fixed: `MemberTimeZones` (decision 12).
10. JRN-05 lists "checklist answers"; JRN-12 builds the checklist. Fixed: JRN-05 stores answers by item key with the
    item's text; JRN-12 builds the items.
11. DATABASE §7 `trade_plans.emotion_before` was a single value; JRN-05 says "list + intensity". Fixed: `emotions_before
    JSONB` + `emotion_before_intensity` (decision 17); the same after the trade.
12. `trades.rule_flags` had no type. Fixed: `JSONB` list of rule names (`[]` by default), written by JRN-13.
13. ADR 0024 names "same account and position id" as the duplicate key; no constraint existed. Fixed:
    `trades_account_position_uq` (partial, where `external_position_id` is set), built by JRN-03.
14. The DATABASE draft had `rule_alerts.details JSONB`. Fixed: `limit_value INT` (the setting at the time); the outcome is
    the flagged trade's result, read by a join.
15. `shared_trades.image_keys` was untyped. Fixed: the copied public keys inside `projection` (`imageKeys`), no extra column.
16. GLOSSARY had no Journal section. Added with this plan.

## 5. Money, accounts, secrets and missing tools

| Need | Fake or local adapter used now | Row in WAITING_ON_USER |
|---|---|---|
| A vision AI chart reader (cost per image) | Local OCR (`TesseractChartImageReader`) in the app image; `NoChartImageReader` locally; values only pre-fill (ADR 0019) | A5 (existing) |
| `tesseract` on the build machine | Not installed on the cloud machine: the real-adapter test is skipped (`assumeTrue`), the parser is tested on recorded OCR text; the app image already installs `tesseract-ocr` | W3 (existing, optional) |
| A real MT5 history report of the owner's demo account | The importer follows MT5's documented "Positions" layout and synthetic fixtures (HTML and CSV) | W16 (new) |
| A chart library | Hand-written SVG charts (decision 24) | A3 (existing) |
| Docker (Testcontainers, compose) | Present on the cloud machine (`dockerd` started by hand) | — |

## 6. End-to-end check

At the close, on the cloud machine, local stack with the app image (`docker compose --profile app up --build`, so
`tesseract` is present; `CHART_READER=tesseract`), short crons where noted. Accounts: the Administrator (TOTP), Members
`amy` and `ben` (verified, `amy`'s profile time zone `Asia/Ho_Chi_Minh`), a published post from Phase 2.

1. `amy` opens `/journal` → the empty state; creates the account "Demo" (MT5, demo, USD, server offset +120, starting
   balance 10 000); `/journal/instruments` shows the seven seeded instruments; she edits XAUUSD's tick value.
2. She creates the setup "London breakout" (H1 and M15, three rules, two confluences).
3. `/journal/settings`: require plan on. A planned XAUUSD long (planned entry, SL, TP, size); "Open" without a plan →
   `409 TRADE_PLAN_REQUIRED`; she writes the plan (thesis, confluences from the setup and one free item, invalidation,
   confidence 4, emotions calm + focused at 2) and answers the checklist (the three rules) → opens it; a partial exit,
   then the final exit → `CLOSED`; the page shows gross, net, initial risk, R (4 decimals), duration and plan vs execution.
4. `ben` calls `GET /api/v1/journal/trades/<amy's id>` → `404`; the Administrator's token → `404`; no admin page lists
   journal data.
5. She pastes a PNG with EXIF GPS data into the images panel → stored, the downloaded bytes carry no EXIF; adds a
   TradingView `https://www.tradingview.com/x/…/` link (shown as a link, no request to TradingView); the usage meter
   shows the bytes. "Read from image" on an MT5 trade-window screenshot fills only empty fields, each marked until
   confirmed; save stays blocked until they are. With `CHART_READER=none` the button says the reader is unavailable.
6. Import: the dry run of the MT5 HTML fixture lists the rows (created, refused with the reason) and stores nothing; the
   import creates the batch; the same report again → 0 created, N updated, and the plan she wrote on one imported trade
   is unchanged; a report with another login → `409 IMPORT_ACCOUNT_MISMATCH`, accepted with "import anyway"; the CSV
   fixture imports too; undo of the first batch deletes exactly its created trades.
7. `/journal` shows "To review: n"; she reviews a closed trade: plan followed partly, mistakes "Moved stop-loss" (cost
   0.5 R) and a custom mistake, emotions after, the lesson linked to the Phase 2 post; entry and exit images side by side;
   "to review" drops by one. She merges the custom mistake into "Early exit" and retires "Hesitated on a valid setup".
8. Rules: max trades per day 1; a second trade entered today → flagged `MAX_PER_DAY`, the bell shows the rule alert within
   seconds; a trade entered 10 minutes after a losing close → `AFTER_LOSS`.
9. `/journal/analytics` for the account: the figures equal the hand-computed fixture of `TradeStatisticsTest` loaded as
   trades (the fixture's CSV through the import); breakdowns by setup, mistake (count, total R lost), instrument,
   weekday and hour in `Asia/Ho_Chi_Minh`; the SVG equity curve in R; the rule alerts with their outcomes.
10. "Export CSV" with the setup filter → a file with every field; a thesis starting with `=` reads `'=` in the cell.
11. Weekly review with a one-minute cron and a closed trade entered last week: the review of last week appears with its
    figures, top mistakes, best and worst trade links; the bell shows "Your weekly review … is ready"; she writes notes
    and the focus for next week, completes it; the list shows it. The next run creates nothing.
12. Share: the preview of a reviewed trade holds no money, size, price, SL/TP, account name or number; she ticks thesis,
    lesson and one image → posted; within seconds a thread by `amy` exists in "Trade reviews" with that exact text and
    the image under `/media/journal/…`; `ben` replies; she edits the trade's exit → the thread is unchanged; unshare →
    the thread answers `404` to a guest, the image URL `404`; the audit log has `trade.shared` and `trade.unshared`.
13. `amy` exports her data → `journal.json` holds accounts, instruments, setups, trades with plans, reviews, mistakes,
    images (keys), imports, weekly reviews, settings, alerts, shares. `ben` (with a journal and a shared trade) deletes
    his account (grace `PT2M`) → his journal rows and files are gone, his shared thread is hidden.
14. `SELECT count(*) FROM <schema>.event_dead_letters` → 0 in journal, forum and notification.

## 7. Risks

| Risk | Mitigation |
|---|---|
| MT5 report layouts differ between builds and terminal languages | Columns by header name; an unknown layout fails naming the missing header (ADR 0024); English reports only (the import dialog says so); W16 asks for a real report |
| A broker's server time shifts with daylight saving (UTC+2/+3) | A fixed offset per account as specified; the account form and the import dialog show the offset in use, so the owner corrects it before importing a report of the other season; recorded as a known limit |
| A shared post leaks private data through free text | Structured fields never include money, sizes or prices (decision 29); the owner sees the exact post first and ticks each text; tests assert the projection's keys |
| Wave 2 has one feature (JRN-02) | It is the core; its slices A and C run one after the other, the C worker may start once the generated types exist |
| Journal frontend files touched by every wave (`TradePage`, `PlanForm`, `JournalLayout`) | Tabs and slots per feature; a later worktree of a wave merges the phase branch before its C slice; integration sub-agent per merge |
| OCR load on the 2 vCPU VPS | ADR 0019's semaphore and timeout; `429 CHART_READER_BUSY` instead of queuing |
| Phase 2 still moving on its branch | Merge it in before each wave (decision 2); Phase 3 touches Phase 2 files only through new files (`MemberTimeZones`, `SharedTradeThreads`) and appended subscribers |
| An ADR number taken by Phase 2 meanwhile | ADR 0032 is renumbered at the merge if Phase 2 adds one first (§10 Open follow-ups) |

## 8. Carried over from earlier phases

Phase 2 has no closing report yet; its items are assigned here when it closes.

| Item | Assigned to |
|---|---|
| `RULE_ALERT` and `WEEKLY_REVIEW_DUE` notification types, reserved in-app only (Phase 2 decision 10) | JRN-13, JRN-11 (subscribers; no preference change) |
| System key `TRADE_REVIEWS` in `forum.categories` (no row seeded) | JRN-15 slice B |
| Site setting `quota.journalImageMb` (500) | JRN-06 |
| `JournalDataExporter` returns an empty part | JRN-01 (filled), every later feature |
| `identity.user.deleted` has no journal subscriber | JRN-01 |
| Permission `JOURNAL_USE` (verified email, no second factor) | Every journal endpoint |
| `check-bundles.mjs` already forbids `features/journal` in the public chunk | JRN-01 C keeps it green |
| W12 (CI as verification), W14 (deleting a banned member) | The owner (WAITING_ON_USER) |

## 9. Closing report

Written by the close's checks-and-documents steps (2b, 2c) on the Linux cloud machine (Docker started by hand,
Java 21, Node 22), 2026-12-12. Step 3 (retrospective, phase status) and the merge are the orchestrator's.

### Features and review

- Every feature of §2 is `Done` (JRN-01 to JRN-15); none is `Blocked`, none `Done (unverified)`, so no feature is
  carried over. Every spec's criteria are ticked and its Result filled. JRN-03's and JRN-05's criteria were left unticked
  by their workers although their Results and tests meet them (`ImportsIT`, 15 tests; `TradePlansIT`, 18 tests); ticked
  at the close.
- The phase-wide code review (build-phase §3 step 1) was **not run**: the branch diff against `main` is about 61k lines
  over 624 files, beyond one review run. Each feature shipped with its own tests and its module checks (§10 Log).

### Checks run

| Check | Result |
|---|---|
| `(cd backend && ./mvnw clean verify)` (step 2a, the orchestrator's run, `/tmp/p3-full.log`) | BUILD SUCCESS: 2290 unit tests + 1219 integration tests, 0 failures, 0 errors; 1 skipped (`TesseractChartImageReaderIT`, no `tesseract` on this machine); JaCoCo report and `spotless:check` in the same run green |
| `./mvnw clean verify -Dmodule=notification` after the close fix below; `spotless:check` | BUILD SUCCESS: 276 unit + 158 integration tests; spotless green |
| frontend `format:check`, `lint`, `typecheck`, after the close fixes | green (`lint`: 0 errors, 1 warning that predates the close: `react-refresh/only-export-components` in `shared/components/SvgChart/LineChart.tsx`) |
| frontend `test` | 179 files, 981 tests passed (an earlier run of `features/journal` alone, while the backend verify ran, had one test time out and passed when run again, as the testing rules allow) |
| frontend `build` (with the bundle check) | green: the entry and the public chunk import no admin, journal or editor code |
| `sh deploy/prod/test/check-env-example.sh` | 34 variables, all listed, none with a value |
| `docker compose -f deploy/compose.yml --profile app config -q`; `docker compose -f deploy/prod/compose.prod.yml --env-file deploy/prod/.env.example config -q` | both green |
| Docker image build, plain `backend/Dockerfile` | not run: as at the Phase 2 close, its `mvnw dependency:go-offline` cannot download here (the build containers do not trust this machine's intercepting HTTPS proxy). `deploy.yml` builds it on the next push of `main` |
| Docker image build, the Phase 2 close's proxy-aware copy of the Dockerfile kept outside the repository (proxy CA and settings in the `web` and `jar` stages only; runtime stage unchanged) | green: frontend build and bundle check inside the build, jar packaged, runtime user `app` (10001), `tesseract` 5.3.4, 663 MB. Built after the frontend close fixes, before the notification title fix |
| `docker compose -f deploy/compose.yml --profile app up -d --wait` with that image and an override file outside the repository (below), then `down -v` | keys-init, web-init exited 0; app, caddy, postgres, mailpit healthy in 15 s; no `ERROR` line in the app log; memory after the run: app 571 MiB, postgres 97 MiB, mailpit 25 MiB, caddy 16 MiB. Containers and volumes removed, ports free |
| Production compose with `DOMAIN=localhost` (close-phase §3) | not run again: Phase 3 changed only `CHART_READER` in `deploy/` (checked by `config -q` and the env check above); the image's runtime stage is unchanged since the Phase 2 close's run |
| Playwright (`test:e2e`) | **not run**: no browser on this machine (the browser download host is blocked here). CI runs the smoke test on every push |

### End-to-end check (§6)

Run against the compose `app` profile through Caddy (`https://localhost:8443`), with an override file outside the
repository: `BOOTSTRAP_ADMIN_EMAIL`, deletion grace `PT2M` and the deletion job every minute, the weekly-review job every
minute (`PLATFORM_JOURNAL_WEEKLYREVIEWCRON`), a raised rate-limit budget; `CHART_READER=tesseract` from the compose file.
Python scripts called the API, read the emails from Mailpit's API and the rows with `psql`. Accounts: the
Administrator (from the bootstrap invitation, TOTP set), `amy` (time zone `Asia/Ho_Chi_Minh`) and `ben`, registered and
verified by mail; the Administrator published the post linked as the lesson. 100 checks passed (7 more for the
set-up), 8 of them rechecks: seven first checks of the scripts expected the wrong thing (a decimal string without
trailing zeros, the dead-letter counts of the dashboard, the outbox's column name, a hand computation in the wrong
order, a filter spanning two accounts, the symbol `XAUUSD` matching `USD`, the preview listing its images apart from
its text) and one passed on an empty answer (the same column name); all passed when rechecked with the right
expectation, with no product defect behind them.

- Steps 1–4: all green. Empty journal; account "Demo" (MT5, demo, USD, +120); the seven seeded instruments; XAUUSD's tick
  value edited; setup "London breakout" (H1, M15; three rules, two confluences); require plan on; "Open" without a plan
  `409 TRADE_PLAN_REQUIRED`; the checklist lists the three rules; plan with a free confluence, confidence 4, calm and
  focused at 2, three answers → complete; opened; partial exit keeps `OPEN`, the final exit `CLOSED`; gross 1500, net
  1500, initial risk 1000, R `1.5`, duration 7200 s, plan vs execution. `ben` and the Administrator's token get `404
  TRADE_NOT_FOUND`; the admin dashboard and user view hold no journal figure (journal is named only in the dead-letter
  counts per module).
- Step 5: green. A PNG with EXIF GPS and a camera tag uploaded; the downloaded bytes carry neither (re-encoded),
  `Cache-Control: private, no-store`; the TradingView link stored as a link (no bytes, no content path); the usage meter
  equals the two files' bytes of the 500 MB quota. **JRN-07:** the reader of the image read a synthetic MT5 trade window
  (the recorded OCR text of `mt5-trade-window.txt` drawn on a PNG) in 0.9 s: symbol, timeframe, direction, entry, SL and
  TP filled; `ben` gets `404`. With the app restarted on `CHART_READER=none`: `GET /chart-reader` `available: false`, a
  reading `409 CHART_READER_UNAVAILABLE`. Not checked: a real MT5 or TradingView screenshot (open item), the
  "fill only empty fields, marked until confirmed, save blocked" behaviour (UI, covered by the form's component tests).
- Step 6: green. The dry run of the MT5 HTML fixture lists 3 rows to create and 3 refused with their reasons (unknown
  instrument, "buy limit", a bad time) and stores nothing (no trade, batch or login hash); the import creates the batch;
  10:00 at +120 is stored as 08:00Z; the same report again → 0 created, 3 updated, the plan written on an imported trade
  unchanged; another login → `409 IMPORT_ACCOUNT_MISMATCH`, then created with `confirmAccount=true`; the CSV fixture 2
  created, 1 refused; undo of the first batch deletes exactly its 3 trades; a second undo `409 IMPORT_ALREADY_UNDONE`.
- Step 7: green. "To review" 6 → 5 after the review (partly; "Moved stop-loss" 0.5 R and a custom mistake 0.25 R;
  frustrated at 3; the lesson linked to the published post); entry and exit images listed for the side-by-side view; the
  custom mistake merged into "Early exit" (1 trade moved, the cost kept); "Hesitated on a valid setup" retired.
- Step 8: green. Max one trade a day: the second entry flagged `MAX_PER_DAY` and the bell shows the rule alert within
  seconds; an entry 10 minutes after a losing close flagged `AFTER_LOSS`; R `-0.3333` (4 decimals, `HALF_UP`); three
  `journal.rule.breached` outbox rows with `rule`, `limit`, `userId`, `alertId`, `tradeId` only. The title read "more than
  1 trades today" (fixed, below).
- Step 9: green, with four hand-computed trades in an account "Stats" instead of `TradeStatisticsTest`'s fixture (no CSV
  of that fixture exists, and an imported trade has no initial SL, so no R): win rate 0.5, average win 1.75 R and loss
  -0.75 R, expectancy 0.5 R and 500, net 2000, profit factor 2.3333, drawdown 1.5 R and 1500 (closed-time order), streaks
  2 and 2; breakdowns by setup, mistake (count 1, 1 R), instrument; a short entered Sunday 20:00Z counts as Monday 03:00
  in `Asia/Ho_Chi_Minh`, hours 3, 8, 9, 10 local; the equity curve 1.5, 3.5, 2.5, 2; the rule-alert summary with outcomes.
- Step 10: green. The CSV with the setup filter: `text/csv` attachment, UTF-8 BOM, 49 columns, one row per trade of the
  setup across both accounts; a thesis `=SUM(1,2) breakout` reads `'=SUM(1,2) breakout`.
- Step 11: green. The one-minute job created `2026-W49` (closed trades of that week) with figures, best and worst trade;
  the bell "Your weekly review for 2026-W49 is ready" with its link; Recompute after a review shows the top mistake;
  notes, focus and completed; the list shows it completed; the next run created nothing (one row, one event).
- Step 12: green. The preview of the reviewed trade holds no money, size, price, SL/TP, account name or mistake; shared
  with thesis, lesson and one image; within seconds thread 2 by `amy` in "Trade reviews" with the preview's text and the
  image under `/media/journal/…` (`200`); `ben` replied; editing the exit (R now 1.75) left the thread unchanged; unshare
  → the thread `404` to a guest and the image URL `404`; the audit log has `trade.shared` and `trade.unshared`
  (`after {threadNumber: 2}`).
- Step 13: green. `amy`'s export mail (token in the fragment) and ZIP: `journal.json` holds `accounts`, `images` (file
  keys), `imports`, `instruments`, `mistakes`, `plans`, `reviews`, `ruleAlerts`, `settings`, `setups`, `shares`,
  `trades`, `weeklyReviews`. `ben` (account, trade, screenshot, review, shared thread) deleted after the two-minute
  grace: his journal rows in eight tables 0, the private screenshot and the public copy gone (`404`), his thread `404`.
- Step 14: `event_dead_letters` 0 in every schema.
- Pages through Caddy (`/journal`, `/journal/analytics`, `/journal/reviews/2026-W49`) answer `200` with the SPA. Not
  clicked (no browser here; component tests cover them): pasting and dropping images, the "Read from image" marks, the
  share dialog's preview, the SVG charts. Clicks left to the owner: `/journal` and its menu, a trade's Plan, Screenshots
  (paste) and Review tabs, the import dialog, `/journal/analytics`, `/journal/reviews/:isoWeek`, the share dialog.

### Fixes made at the close

- `NotificationTitle.ruleAlert`: "more than 1 trades today" and "within 1 minutes" for a limit of 1 → singular (JRN-13
  Result; `NotificationValuesTest`). The image of the end-to-end run predates this fix.
- `features/journal/checklist/schemas.ts` `withAnswer` cuts the answers at 40, the listed items' first, so a plan saved
  many times no longer passes JRN-05's limit with "Earlier answers" (§10 follow-up; JRN-12 Result; new test).
- `features/journal/trades/api.ts` `useActiveSetups` uses JRN-04's `useSetups` (§10 follow-up; JRN-02 Result).
- `features/journal/mistakes/api.ts`: the unused hooks `useTradeMistakes` and `useReplaceTradeMistakes` removed; the
  endpoints stay as JRN-09 §2 specifies (§10 follow-up; JRN-09 Result).
- `errorMessages.ts`: `TRADE_NOT_CLOSED` reads "Only a closed trade can be reviewed or shared. Enter its exits first."
  (§10 follow-up; JRN-15 Result).

### Documents brought up to date (2c)

- `DATABASE.md`: journal and forum's `shared_trade_threads` marked built (header note, overview table, §6 and §7
  headings); the content row of the overview, left "draft" by Phase 2, marked built. Every table of the journal
  migrations (18) has its row with its migration.
- `ARCHITECTURE.md` §7.3: the audited actions name `trade.shared` and `trade.unshared` (decision 30); §6.4: the
  `identity.export.ready` row no longer calls itself the only event type without a past tense.
- `CODING_RULES.md` (module boundaries): the two fixed exceptions to the past-tense event verb (`identity.export.ready`,
  `journal.weekly-review.due`), as `ModuleSqlBoundaryTest` checks them (§10 follow-up confirmed, no rename).
- JRN-03, JRN-05 criteria ticked; JRN-09 §2 names `409 MISTAKE_LIMIT_REACHED`; close notes in the Results of JRN-02,
  JRN-09, JRN-12, JRN-13, JRN-15.
- Checked against the code with no change needed: ARCHITECTURE §6.4 (the four journal event types the code publishes,
  `journal.audit.recorded`, the subscribers `journal.account-deletion`, `notification.rule-alert`,
  `notification.weekly-review-due`, `forum.shared-trade`), §11 (`journal.weekly-review`); the 42 environment variables of
  `application*.yml` all in LOCAL_DEVELOPMENT (`CHART_READER` also in `.env.example` and both compose files); ADR 0032
  is the only ADR of that number after the merge of Phase 2 (§10 follow-up settled, no renumbering); the 15 specs'
  statuses equal §2's; W16 is in WAITING_ON_USER.

### Retrospective

- Five waves of three parallel worktrees ran without a blocked feature; every merge conflict sat in the per-feature
  extension points of the journal (`JournalDataExporter`, `JournalAccountDeletion`, `TradeService`, `TradeListItem`, the
  journal routes and menu) and in identity's `DataExportIT`. Proposal: let each feature register its export and erase
  parts as beans (as `TradeDeletionHook` does) so parallel features stop editing the same constructor.
- A full usage stop cut off one wave; the relaunched agents continued from their partial worktrees. Proposal: the
  feature brief asks for a short state note in the spec's §7 before each long build, so a relaunch knows where to start.
- Two workers again left criteria unticked although their tests met them (JRN-03, JRN-05), as in Phase 2. Proposal (as
  Phase 2): the brief's last step checks the ticks against the Result.
- The end-to-end run found the only product defects of the close (the rule-alert plural). Proposal: keep the scripted
  end-to-end run of §6 at every close; reuse its scripts as a starting point next time.

### Open items

- W16: check the MT5 parser against a real report of the owner's demo account (the list in JRN-03 §7).
- JRN-07: `TesseractChartImageReaderIT` has not run (no `tesseract` outside the image here); the reader in the image read
  a synthetic MT5 trade window only. Re-record the OCR fixtures of `ChartTextParserTest` from real MT5 and TradingView
  screenshots in the app image or with W3. Reading from an image on the new-trade form (before the trade exists) is left
  out.
- JRN-15: the removal of the public image copies on a rolled-back share has no test that forces a rollback after the
  copies are written.
- The JSON-problem decoder of an `arraybuffer` download exists twice (`features/dataexport/api.ts`,
  `features/journal/trades/api.ts`); move it to `shared/api` when a third download needs it.
- The `lint` warning in `shared/components/SvgChart/LineChart.tsx` (a non-component export beside the component): move
  the helper into its own file.
- The unmodified Dockerfile was not built here; read `deploy.yml`'s run on the merge into `main` before relying on the
  image. Playwright was not run (no browser); CI's run on the push covers the smoke test.
- Known limit kept (§7): a broker's daylight-saving shift needs the owner to change the account's server offset before
  importing a report of the other season.

## 10. Orchestrator notes

### Standing constraints

**Machine.** The Linux cloud machine with Docker, Java 21 and Node 22. Start Docker with `dockerd` (in the background)
when `docker info` fails; in `frontend/` run `corepack pnpm <x>`. Every check runs here, so features are `Done`, not
`Done (unverified)`. Integration tests take times from the application `Clock`, never PostgreSQL's `now()`. Start every
session with `git fetch origin` and `git pull --ff-only` on `feat/phase-3/build`.

**Phase 2 alongside (decision 2).** Before each wave starts, merge `origin/feat/phase-2/build` (once Phase 2 is merged:
`origin/main`) into `feat/phase-3/build` (a merge, never a rebase), resolve with one integration sub-agent, run the
touched modules' checks, push. Phase 3 edits Phase 2 files only where a spec says so (forum seed and subscriber,
notification subscribers, the new identity facade file).

**Parallel waves.** A wave's features start together, each in `.worktrees/<ID>` (excluded through `.git/info/exclude`)
on branch `feat/<ID>-<name>` created from the current `feat/phase-3/build`, never from `main`, and never pushed. In a
worktree, fresh sub-agents build the slices one after another (A, B, D, C as listed in §2); the worker does not commit to
the phase branch. The orchestrator merges finished features in the wave's listed order: `git merge --squash
feat/<ID>-<name>` into `feat/phase-3/build`, conflicts resolved by one integration sub-agent, then `sh
scripts/gen-api.sh`, the module checks of every module the feature touched (`-Dmodule=<m>`), `spotless:check`, the
frontend checks; one commit per feature (`feat(journal): <ID> <summary>`), `git pull --ff-only` before the push, push.
Never force-push. A later worktree of the same wave merges the phase branch into itself before its own merge when it
touches the files listed for the wave. Remove the worktree and its branch after the merge.

**Shared files.** `api.ts` is never merged by hand. ARCHITECTURE §6.1, §6.4 and §11 rows for the planned facades, events
and jobs are written by this plan: a worker adjusts its own row only. DATABASE §7: a worker edits only its own tables'
rows. `errorMessages.ts`: one line per new code. Each feature adds its tables to `JournalDataExporter` and
`JournalAccountDeletion` in its own lines.

**Rules carried from Phases 1 and 2.** `@SpringBootTest` outside `app` names `PlatformApplication` and `@Import`s nested
test configurations; web-slice tests name their controllers and import `SecurityConfig` with
`WebSliceSecurityTestConfig`; integration tests assert only on rows they created; never a per-class rate-limit budget;
controllers avoid generic method names; every journal test of another member's row expects `404`, and one test per
feature shows that an Administrator's token gets `404` too.

**Close.** Three sub-agents: checks (full `clean verify` once), end-to-end and deploy (§6), documents; each appends a Log
line here. The §9 report lists the retrospective's proposals.

### Open follow-ups

- ADR 0032: if Phase 2 adds an ADR numbered 0032 before Phase 3 merges, renumber this one (file, `docs/README.md` row,
  links in this plan, JRN-15 and ARCHITECTURE) at the merge of Phase 2 into the phase branch. *Settled at the close: Phase 2
  ended at ADR 0031, no renumbering.*
- The phase merges into `main` only after Phase 2 is `Done` and merged (decision 2). *Settled: Phase 2 is merged into `main`
  and `origin/main` into the phase branch.*
- `useActiveSetups` in `features/journal/trades/api.ts` may use JRN-04's setups hook instead. *Done at the close.*
- W16: check the MT5 parser against a real report (the list in JRN-03 §7) once the owner provides one.
- JRN-07: run `TesseractChartImageReaderIT` and re-record the OCR fixtures of `ChartTextParserTest` from real MT5 and
  TradingView screenshots on a machine with `tesseract` (the app image, or W3); reading from an image on the new-trade
  form needs an image before the trade exists (not in JRN-06), left out.
- JRN-09 added `MISTAKE_LIMIT_REACHED` (200 per member), outside its spec's table. *Added to JRN-09 §2 at the close.*
- `PUT /api/v1/journal/trades/{id}/mistakes` and its hook `useReplaceTradeMistakes` are unused by the SPA since JRN-08
  (the Review writes the Mistakes); keep or drop at the close. *Settled: the endpoints stay (JRN-09 §2, test set-up), the
  two unused hooks were removed.*
- JRN-12: "Earlier answers" are kept on every save, so a plan re-opened many times could pass the limit of 40 checklist
  answers (`400`); trim them at the close if it matters. *Done at the close (`withAnswer` cuts at 40).*
- JRN-11: `ModuleSqlBoundaryTest` accepts `due` as an event-type verb for `journal.weekly-review.due`; confirm at the
  close or rename the event (a version raise). *Confirmed at the close: kept, written into CODING_RULES.*

- The JSON-problem decoder of an `arraybuffer` download exists twice (`features/dataexport/api.ts`, JRN-14's
  `features/journal/trades/api.ts`); move it to `shared/api` at the close if a third download needs it.
- JRN-10: mount `RuleAlertsPanel` (`features/journal/rules/components`, prop `filter`: the page's `TradeFilter`) on
  `/journal/analytics` and remove it from `JournalHomePage` (hand-over from JRN-13). *Done by JRN-10.*
- JRN-15: `409 TRADE_NOT_CLOSED` is shared with the Review (`ReviewErrorCode`), so its SPA message speaks of reviewing;
  the share dialog only opens on a closed trade. Reword the message at the close if a share can still meet it. *Reworded
  at the close.*
- JRN-15: the removal of the public image copies on a rolled-back share (as JRN-06's upload) has no test that forces a
  rollback after the copies are written.

### Log

- Plan written (15 features in 6 waves; ADR 0032; W16).
- JRN-01 built (A journal, C frontend): accounts and instruments with seeded defaults, the exporter part, the
  `journal.account-deletion` subscriber, the `journal` route group with `JOURNAL_MENU`; all module and frontend checks green.
- JRN-04 built (A journal, C frontend): Setups with ordered rules and confluences, the exporter and deletion parts,
  `/journal/setups` cards and the `/journal/setups/:id` editor with a keyboard-accessible ordered list; journal, identity
  and frontend checks green.
- JRN-02 built (A journal, C frontend): trades with exits and tags, decision 8 results, `TradeFilter`, the JRN-13 entry
  hook, real in-use tests for accounts, instruments and setups, the trade pages; all module and frontend checks green.
- JRN-03 built (A journal, C frontend): `import_batches`, the MT5 HTML and CSV readers on hand-made fixtures, dry run,
  upsert by position id, login hash, undo, the exporter and deletion parts, `ImportDialog` and `/journal/imports`;
  journal, app and frontend checks green.
- JRN-05 built (A journal, C frontend): trade plans, checklist answers and journal settings, the require-plan check on
  opening and on creating as open, the exporter and deletion parts, the Plan tab and `/journal/settings`; journal,
  identity and frontend checks green.
- JRN-06 built (A journal, C frontend): private trade screenshots (upload, paste, drop) and TradingView links by stage,
  the quota by one conditional `UPDATE` of `storage_usage`, 20 per trade, `TradeDeletionHook`, the exporter and deletion
  parts, the "Screenshots" tab with blob loading and the usage meter; journal and frontend checks green.
- JRN-09 built (A journal, C frontend): Mistakes with 14 seeded defaults per member, merge and retire (d21), Trade
  Mistakes with cost in R through `TradeMistakes.replace`, exporter and deletion parts, `/journal/mistakes`,
  `TradeMistakesField` on a "Mistakes" tab of the trade page; journal and frontend checks green.
- JRN-03 follow-ups closed: the undo of an import runs every `TradeDeletionHook` (image bytes and files of the created
  trades), and `TradesWithNotes` beans for plans and images count them in the undo confirmation; journal checks green.
- JRN-07 built (A journal, D deploy, C frontend): `ChartImageReader` port with `TesseractChartImageReader` (one process,
  20 s, `429 CHART_READER_BUSY`) and `NoChartImageReader`, `ChartTextParser` for MT5 and TradingView texts,
  `CHART_READER` in the compose files and `.env.example`, "Read from image" with confirm marks in the edit form and the
  open dialog; journal, common and frontend checks green (`TesseractChartImageReaderIT` skipped without `tesseract`).
- JRN-08 built (A journal, C frontend): `trade_reviews` with the Mistakes written through `TradeMistakes.replace` in the
  Review's transaction, the lesson post checked through `PostDirectory`, "to review" as a `TradeFilter` part, the
  `ReviewedTrades` bean, exporter and deletion parts, the "Review" tab (replacing "Mistakes") with entry and exit images
  side by side, "To review (n)" on `/journal`; journal and frontend checks green.
- JRN-12 built (A journal, C frontend): `GET /checklist` from the Setup's Rules and the three most frequent Mistakes of
  the latest 30 Closed trades (`ChecklistBuilder`), `PreTradeChecklist` on the Plan tab and in the new trade's plan
  section, answers saved with the plan; journal and frontend checks green.
- JRN-13 built (A journal, B identity, B2 notification, C frontend): `rule_alerts`, the rule check on every new entry
  through `TradeEntryHook` (d26), flags in `trades.rule_flags`, `journal.rule.breached` for entries under 24 hours,
  the alert list and per-rule summary on the Trade filter, `identity.facade.MemberTimeZones` (d12),
  `notification.rule-alert` → `RULE_ALERT`, flag badges and `RuleAlertsPanel` on `/journal`; journal, identity,
  notification, app and frontend checks green.
- JRN-10 built (A journal, C frontend): `GET /analytics` from the pure `TradeStatistics` over one projection of the
  filter's closed trades (d23, at most 20 000), `TradeAnalytics.statisticsOf` for JRN-11, `shared/components/SvgChart`
  (d24), `/journal/analytics` with several accounts, tiles, charts, breakdowns and `RuleAlertsPanel` moved from
  `/journal`; journal and frontend checks green.
- JRN-14 built (A journal, C frontend): `GET /trades/export` as a streamed RFC 4180 CSV with a BOM and the formula
  guard, 49 columns from one query plus five batched child reads per 500 Trades, at most 20 000 rows
  (`EXPORT_TOO_LARGE`), "Export CSV" on the trade list with the current filter; journal and frontend checks green.
- JRN-15 built (A journal, B forum, C frontend): `shared_trades`, the post rendered once by the journal (d28, d29) as
  the preview and the share, public re-encoded image copies, `journal.facade.SharedTradeView`, `journal.trade.shared` /
  `.unshared` with the audit (d30), unshare on a Trade deletion and first in the account deletion; the "Trade reviews"
  seed, `shared_trade_threads`, `forum.shared-trade`, `forum.facade.SharedTradeThreads`; `ShareTradeDialog` on a closed
  Trade and `/journal/shares`; journal, forum, app, identity and frontend checks green.
- JRN-11 built (A journal, B notification, C frontend): `weekly_reviews` with the snapshot from
  `TradeAnalytics.statisticsOf` per ISO week in the member's zone, the hourly `journal.weekly-review` job (d25),
  `journal.weekly-review.due` → `WEEKLY_REVIEW_DUE`, create a past week, Recompute until completed, exporter and
  deletion parts, `/journal/reviews` and `/journal/reviews/:isoWeek`, the open review on `/journal`; journal,
  notification, identity and frontend checks green.
- Close steps 2b and 2c (end-to-end and deploy, documents): image built with the proxy-aware Dockerfile outside the
  repository, compose `app` profile up and `down -v`, §6 run by scripts (100 checks green, JRN-07 read a synthetic MT5
  window in the image), deploy checks green; fixes: rule-alert title singular, checklist answers cut at 40,
  `useActiveSetups` on JRN-04's hook, unused trade-mistake hooks removed, `TRADE_NOT_CLOSED` message; documents brought
  up to date and §9 drafted; notification module and all frontend checks green; the phase-wide review not run (diff size).
