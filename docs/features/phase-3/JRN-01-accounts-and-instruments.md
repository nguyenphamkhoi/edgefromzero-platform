# JRN-01 — Accounts and instruments

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Planned |
| Depends on | — |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-01 |

Slices: A journal · C frontend. Migration prefix `V2026121301`.

## 1. Goal

A member keeps their Trading accounts (one per broker account they journal) and their Instruments (contract
specifications used to compute results); nobody else can see either. This feature also lays the journal module's
skeleton: the `journal` route group, the data export part and the account-deletion subscriber that every later feature
extends.

## 2. API

Every endpoint needs `JOURNAL_USE` and acts on the caller's rows only.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/accounts?archived=false\|true\|all&page&size` | `JOURNAL_USE` | — | `200 {items:[{id, name, broker, platform, kind, currency, serverUtcOffsetMinutes, startingBalance, archived, loginLinked, version}], page, size, total}` by name | `400 VALIDATION_FAILED` |
| POST | `/api/v1/journal/accounts` | `JOURNAL_USE` | `{name, broker, platform, kind, currency, serverUtcOffsetMinutes, startingBalance}` | `201 {account}` | `400`, `409 ACCOUNT_NAME_TAKEN` |
| PUT | `/api/v1/journal/accounts/{id}` | `JOURNAL_USE` | `{name, broker, platform, kind, currency, serverUtcOffsetMinutes, startingBalance, archived, version}` | `200 {account}` | `400`, `404 TRADING_ACCOUNT_NOT_FOUND`, `409 ACCOUNT_NAME_TAKEN`, `409 CONFLICT` |
| DELETE | `/api/v1/journal/accounts/{id}` | `JOURNAL_USE` | — | `204` | `404 TRADING_ACCOUNT_NOT_FOUND`, `409 ACCOUNT_IN_USE` |
| GET | `/api/v1/journal/instruments?page&size` | `JOURNAL_USE` | — | `200 {items:[{id, symbol, contractSize, tickSize, tickValue, digits, quoteCurrency, version}], …}` by symbol; seeds the defaults first | `400` |
| POST | `/api/v1/journal/instruments` | `JOURNAL_USE` | `{symbol, contractSize, tickSize, tickValue, digits, quoteCurrency}` | `201 {instrument}` | `400`, `409 INSTRUMENT_SYMBOL_TAKEN` |
| PUT | `/api/v1/journal/instruments/{id}` | `JOURNAL_USE` | `{… , version}` | `200 {instrument}` | `400`, `404 INSTRUMENT_NOT_FOUND`, `409 INSTRUMENT_SYMBOL_TAKEN`, `409 CONFLICT` |
| DELETE | `/api/v1/journal/instruments/{id}` | `JOURNAL_USE` | — | `204` | `404 INSTRUMENT_NOT_FOUND`, `409 INSTRUMENT_IN_USE` |

Method names: `listMyTradingAccounts`, `createTradingAccount`, `updateTradingAccount`, `deleteTradingAccount`,
`listMyInstruments`, `createInstrument`, `updateInstrument`, `deleteInstrument`. Money and prices travel as JSON strings
of decimals (`BigDecimal`), never as floating point.

## 3. Rules and acceptance criteria

- [ ] Trading accounts (name, broker, platform, demo or live, currency, server UTC offset, starting balance, archived); instruments per user from a seed list (XAUUSD, EURUSD, GBPUSD, USDJPY, US30, NAS100, BTCUSD) with contract size, tick size, tick value, digits; editable
- [ ] Name 1–50 characters after trimming, unique per member (`trading_accounts_user_name_uq` → `409 ACCOUNT_NAME_TAKEN`, also under concurrency); broker ≤ 50; platform `MT5`/`OTHER`; kind `DEMO`/`LIVE`; currency three upper-case letters (ISO 4217 form); server offset −720 to +840 minutes in steps of 15; starting balance ≥ 0 with at most 4 decimals; each broken rule `400 VALIDATION_FAILED` (derived)
- [ ] The first instruments read (or the first account created) copies the seven defaults into the member's own rows, once (`ON CONFLICT DO NOTHING`; two parallel first reads make seven rows), with these values for a USD account: XAUUSD 100 / 0.01 / 1 / 2 / USD; EURUSD and GBPUSD 100 000 / 0.00001 / 1 / 5 / USD; USDJPY 100 000 / 0.001 / 0.67 / 3 / JPY; US30, NAS100, BTCUSD 1 / 0.01 / 0.01 / 2 / USD (contract size / tick size / tick value / digits / quote currency); the page says to match them to the broker's specification (decision 6, derived)
- [ ] Symbol 1–20 of `[A-Za-z0-9._-]`, unique per member case-insensitively (`instruments_user_symbol_uq` on `lower(symbol)`); contract size, tick size and tick value > 0; digits 0–8; quote currency three letters; tick value is in the account currency (decision 8) (derived)
- [ ] An account or instrument that a trade uses cannot be deleted: `409 ACCOUNT_IN_USE` / `INSTRUMENT_IN_USE` from the foreign key by name; an account is archived instead (archived accounts are hidden from pickers, kept in lists with `archived=true` or `all`) (decision 34; the check is real once JRN-02 adds `trades`; hand-over to JRN-02 with its test) (derived)
- [ ] Another member's account or instrument id answers `404` on every endpoint, also for an Administrator's token (derived)
- [ ] `loginLinked` is true when an import stored the login hash (JRN-03); the number itself is never stored or shown (decision 14) (derived)
- [ ] `JournalDataExporter` exports accounts and instruments (`journal.json`); `journal.account-deletion` on `identity.user.deleted` deletes every journal row of the account, inbox-checked, idempotent; both are the place later features extend (decision 32) (derived)

## 4. Data and events

DATABASE §7 `trading_accounts` (S, V): `user_id`, `name`, `broker`, `platform`, `kind`, `currency CHAR(3)`,
`server_utc_offset_minutes`, `starting_balance NUMERIC(19,4)`, `login_number_hash CHAR(64)` (null), `archived`;
`trading_accounts_user_name_uq`, `trading_accounts_id_user_uq` (`id`, `user_id`, for composite foreign keys), checks on
platform, kind, currency, offset. `instruments` (S, V): `user_id`, `symbol`, `contract_size NUMERIC(20,8)`,
`tick_size NUMERIC(20,8)`, `tick_value NUMERIC(19,4)`, `digits`, `quote_currency`, `seed_key` (null for a member's own);
`instruments_user_symbol_uq`, `instruments_id_user_uq`. Migration `V202612130100__journal_accounts_and_instruments.sql`.
Packages `journal.account`, `journal.instrument`, `journal.deletion` (`JournalAccountDeletion`, subscriber name
`journal.account-deletion`, pattern `identity.user.deleted`, schema `journal`). No event published.

## 5. Security

`@PreAuthorize("hasAuthority('JOURNAL_USE')")` on every application method; every statement filters `user_id = :sub`;
no admin endpoint and no facade reads these rows (ADR 0024). Plain-text fields rendered as text. Not audited
(decision 30).

## 6. Frontend

New lazy group `journal` (`app/groups/journal.tsx`, `lazyGroups.ts`, `router.tsx`) with `JournalLayout` (side menu:
Home, Trades later, Accounts, Instruments, …), routes behind `<Can perm="JOURNAL_USE">`; a "Journal" link in the public
header for members with the permission. `/journal` (home: an empty state "Add your first account" until trades exist),
`/journal/accounts` (table, create/edit dialog, archive toggle, delete with the server's refusal shown),
`/journal/instruments` (table, edit dialog, the note on broker values). `usePageTitle` on each. `features/journal/`
(`api.ts` with a key factory, `types.ts`, `schemas.ts`). `check-bundles.mjs` stays green.

## 7. Result
