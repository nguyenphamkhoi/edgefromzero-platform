# 0024. MT5 report import with jsoup and the JDK; the journal is private and leaves only anonymised

- Status: Accepted
- Date: 2026-12-06
- Feature: JRN-03, JRN-15, IDN-12

## Context

The owner trades MT5 demo accounts (`edgefromzero-trading`). MT5's history report can be saved as HTML, and trades are
also kept in CSV files. The journal holds money amounts, account numbers and personal mistakes: the most private data of
the platform.

## Decision

1. **Import:** `POST /api/v1/journal/accounts/{id}/imports` takes an MT5 report (HTML, parsed with jsoup) or a CSV (parsed
   by a small RFC 4180 reader in the journal module), at most 5 MB. The "Positions" section maps to trades (position id,
   symbol, type, volume, open and close time and price, S/L, T/P, commission, swap, profit). Times are in the broker's
   server time: each trading account stores its server's UTC offset and the import converts to UTC. A trade already
   imported (same account and position id) is updated only in its execution fields; the plan and review fields are never
   touched. The result lists created, updated and refused rows with the reason.
2. **Privacy:** every journal query filters by `user_id = sub`; no admin endpoint, facade method or dashboard figure reads
   journal rows, except: the owner's data export (`journal.facade.PersonalDataExporter`), the total storage used (a number),
   and the anonymised projection of a trade the owner chose to share.
3. **Sharing** (JRN-15): the shared projection holds instrument, direction, timeframe, dates (day only), R-multiple, setup
   name, the reasons and lessons the owner chose, and the images the owner ticked (copied, re-encoded, into the public
   area); never money amounts, sizes, prices, account names or numbers. The owner sees the exact text before posting.

## Consequences

- No library; MT5 report layouts that change between builds are handled by header names, not column positions, and an
  unknown layout fails the import with the missing header named.
- Administrators can moderate a shared thread like any other, but cannot open the journal behind it.
