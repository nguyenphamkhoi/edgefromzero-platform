# JRN-15 — Share a trade anonymised

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ forum, frontend) |
| Status | Done |
| Depends on | JRN-05, JRN-06, JRN-08 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-15 |

Slices: A journal · B forum · C frontend. Migration prefix `V2026121314` (journal and forum).

## 1. Goal

The member shares one closed trade with the community: they choose which texts and images go out, see the exact post,
and it appears as their thread in the "Trade reviews" category without money, sizes, prices or account details. The
shared copy never changes with the trade; unsharing hides the thread
([ADR 0024](../../adr/0024-mt5-report-import-and-journal-privacy.md),
[ADR 0032](../../adr/0032-a-shared-trade-is-rendered-by-the-journal-and-posted-as-is.md)).

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/journal/trades/{id}/share-preview` | `JOURNAL_USE` + `FORUM_PARTICIPATE` | `{fields:[…], imageIds:[…]}` | `200 {title, bodyHtml, images:[{imageId, stage}]}` (nothing stored) | `400 VALIDATION_FAILED`, `404 TRADE_NOT_FOUND`, `404 IMAGE_NOT_FOUND`, `409 TRADE_NOT_CLOSED` |
| POST | `/api/v1/journal/trades/{id}/shares` | `JOURNAL_USE` + `FORUM_PARTICIPATE` | the same | `201 {id, tradeId, title, status, sharedAt}` | the preview's, `403 MEMBER_MUTED`, `409 TRADE_ALREADY_SHARED` |
| GET | `/api/v1/journal/shares?page&size` | `JOURNAL_USE` | — | `200 {items:[{id, tradeId, title, status, sharedAt, unsharedAt, thread:{number, slug}\|null}], …}` newest first | `400` |
| POST | `/api/v1/journal/shares/{id}/unshare` | `JOURNAL_USE` | — | `200 {share}` (`UNSHARED`) | `404 SHARE_NOT_FOUND`, `409 SHARE_ALREADY_UNSHARED` |

`fields` is a subset of `THESIS`, `CONFLUENCES`, `HTF_CONTEXT`, `INVALIDATION`, `WENT_WELL`, `LESSON`. Method names:
`previewTradeShare`, `shareTrade`, `listMyShares`, `unshareTrade`.

## 3. Rules and acceptance criteria

- [x] ADR 0024: choose fields and images, preview the exact post (no money amounts, sizes, prices, account names or numbers), post to the "Trade reviews" category as the owner; the shared copy does not change when the trade is edited; unshare hides the thread
- [x] Only a `CLOSED` trade (`409 TRADE_NOT_CLOSED`); at most one `SHARED` share per trade (`409 TRADE_ALREADY_SHARED`, partial unique index `shared_trades_trade_shared_uq`); a re-share after unsharing is a new share and a new thread (decision 28, derived)
- [x] The post (decision 29) always holds: the instrument symbol, direction, the trade's timeframe if set, the setup name if set, entry and exit days (`yyyy-MM-dd` in the member's time zone), the R-multiple if set; plus the ticked texts and images (≤ 6, file images only). Never money (results, commission, swap, initial risk, balance), sizes, prices (entry, exits, SL, TP, planned values), account names, brokers, login data, mistakes or their costs, tags; a test serialises the projection and asserts its key set and that none of the trade's price, size or money values appears in the HTML (derived)
- [x] The title is `<SYMBOL> <long|short>` + ` · <setup>` + ` · <±R.RR>R` when set (10–120 characters, padded with " trade review" when shorter); the body is HTML built by the journal with every text escaped and the texts' line breaks kept, passed through `common.html.HtmlSanitizer` with the forum policy; the images are copied, re-encoded, to `public/journal/<yyyy>/<uuid>.<ext>` at share time and appended to the body as `<img src="/media/journal/…" alt="<stage>">`; the preview's `bodyHtml` is exactly the posted body without those image elements, and the preview shows the chosen images from the private originals; the page says free text is posted as written (decision 28, derived)
- [x] Sharing needs `JOURNAL_USE` and `FORUM_PARTICIPATE`; a member with an active Mute (`identity.facade.MemberDirectory.find`) → `403 MEMBER_MUTED` (derived)
- [x] The share writes `shared_trades` (status `SHARED`, `projection` with title, body, image keys), the audit entry `trade.shared` and `journal.trade.shared` (v1, payload `shareId`, `userId`) in one transaction; the image copies are written before the commit and removed if it rolls back (derived)
- [x] `journal.facade.SharedTradeView.find(shareId)` → `{shareId, ownerId, title, bodyHtml, status}` of the stored projection only; it is the one facade method that returns journal data and returns nothing else (B7, a test per method) (derived)
- [x] B forum: migration seeds the System category "Trade reviews" (`TRADE_REVIEWS`, slug `trade-reviews`, `who_can_start STAFF`, not Q&A, fixed id `0193b5a0-0000-7000-8000-000000000002`) and creates `shared_trade_threads`; subscriber `forum.shared-trade` on `journal.trade.shared` reads `SharedTradeView`, creates one thread in that category with the owner as author and the HTML as the first post (no trust-level limits, Auto-watch as the owner's setting; `ON CONFLICT (share_id) DO NOTHING`), and does nothing when the share is no longer `SHARED`; on `journal.trade.unshared` it hides the thread with FRM-08's hide, actor `system`, reason "Unshared by the author"; both inbox-checked and idempotent; `forum.facade.SharedTradeThreads.threadsOf(Set<UUID> shareIds)` → number and slug of visible threads (derived)
- [x] The shared copy is fixed: editing, re-reviewing or deleting the trade changes nothing in the thread; deleting the trade unshares its share first (derived)
- [x] Unshare: status `UNSHARED`, `unshared_at`, audit `trade.unshared`, `journal.trade.unshared` (v1, `shareId`, `userId`) in one transaction; the public image copies are deleted after the commit; a guest then gets `404` for the thread and the image URLs (derived)
- [x] (hand-over to JRN-01's deletion) `journal.account-deletion` unshares every `SHARED` share (events written) before deleting the member's rows (decision 32) (derived)
- [x] Another member's trade, image or share → `404`, also for an Administrator's token; shares (projection, status, times) are in the data export (derived)

## 4. Data and events

Journal: DATABASE §7 `shared_trades` (S): `user_id`, `trade_id` (foreign key with `user_id`), `projection JSONB`
(`title`, `bodyHtml`, `imageKeys`), `status` (`SHARED`/`UNSHARED`), `shared_at`, `unshared_at`;
`shared_trades_status_chk`, `shared_trades_trade_shared_uq` (`trade_id` where `SHARED`), index (`user_id`,
`shared_at DESC`). Migration `journal/V202612131400__journal_shared_trades.sql`. Package `journal.share`; facade
`journal.facade.SharedTradeView`. Events `journal.trade.shared`, `journal.trade.unshared` (v1); audit `trade.shared`,
`trade.unshared` as `journal.audit.recorded` (actor the owner, target `shared-trade`/id, no journal content). Forum:
migration `forum/V202612131400__forum_trade_reviews.sql` (seed, `shared_trade_threads`: `share_id` primary key,
`thread_id` foreign key, `created_at`), package `forum.sharedtrade` (`SharedTradeSubscriber`, `SharedTradeThreads`
facade implementation); `forum.facade.SharedTradeThreads`. ARCHITECTURE §6.1, §6.4.

## 5. Security

Journal side: `JOURNAL_USE` + `FORUM_PARTICIPATE`, `user_id = :sub`, Mute check. Only the anonymised projection leaves
the module (ADR 0024, B7). The public images are re-encoded copies (no EXIF). Forum side: the thread is a normal
thread that Moderators moderate; they never reach the journal behind it. Audited share and unshare.

## 6. Frontend

Journal chunk: "Share to the forum" on a closed trade's page opens `ShareTradeDialog` (always-included facts listed,
checkboxes for the six texts that have content and for the file images, "Preview" showing the server's HTML through
`RichTextView` with private images, the note on free text, "Post"); after posting, a link to the thread once it exists
(polls `/shares` a few times). `/journal/shares` (title, status, thread link, Unshare with confirmation). Menu entry
"Shared trades". Forum pages need no change (the category is a normal System category). Tests: unticked texts are absent
from the request, the preview renders, unshare asks first.

## 7. Result

Built in three slices (A journal, B forum, C frontend) on `feat/JRN-15-share-a-trade-anonymised`.

- **Journal (A):** `journal/V202612131400__journal_shared_trades.sql`; package `journal.share`: `SharedTradePost`
  (domain renderer of the title and the escaped body), `SharePostRenderer` (reads the owner's Trade, Plan, Review and
  file images; sanitizes with the forum policy), `TradeShares` (`previewTradeShare`, `shareTrade`, `listMyShares`,
  `unshareTrade`), `ShareRecords` (audit `trade.shared` / `trade.unshared`, the events, the copies' deletion after the
  commit), `SharedTradeCleanup` (a `TradeDeletionHook`: a deleted Trade's share is unshared first), `SharedTradeErasure`
  (one line in `JournalAccountDeletion`, first), `SharedTradeExport` (one line in `JournalDataExporter`, key `shares`),
  `SharedTradeViews` (the facade `journal.facade.SharedTradeView`). Error codes `MEMBER_MUTED`,
  `TRADE_ALREADY_SHARED`, `SHARE_NOT_FOUND`, `SHARE_ALREADY_UNSHARED` (`ShareErrorCode`).
- **Forum (B):** `forum/V202612131400__forum_trade_reviews.sql` (seed and `shared_trade_threads`); package
  `forum.sharedtrade`: `SharedTradePosts`, `SharedTradeSubscriber` (`forum.shared-trade`), `JdbcSharedTradeThreads`
  (store and the facade `forum.facade.SharedTradeThreads`). `CategoriesIT` checks the seed.
- **Frontend (C):** `features/journal/shares` (`api.ts`, `types.ts`, `schemas.ts`, `ShareTradeDialog`, `SharesPage`),
  "Share to the forum" on a closed Trade's page (behind `<Can perm="FORUM_PARTICIPATE">`), route `/journal/shares` and
  the menu entry "Shared trades"; three new lines in `errorMessages.ts`.
- **Tests:** `SharedTradePostTest` (title, escaping, line breaks, order), `TradeSharesIT` (11: the preview's exact post
  without money, sizes, prices or account values and nothing stored; the projection's key set; public copies;
  outbox and audit; the fixed copy; the facade's components; one SHARED per Trade; unshare and re-share; validation,
  forbidden, another member's rows → 404 also for an Administrator, not found, conflicts; the Mute; the Trade deletion;
  the export and the account deletion), `SharedTradeThreadsIT` (5: one Thread as the owner with the stored HTML, twice
  delivered; Watching; skip when no longer shared; hide as `system`; the facade), `DataExportIT` and
  `JournalDataExporterTest` updated; Vitest: `ShareTradeDialog.test.tsx`, `SharesPage.test.tsx`, `schemas.test.ts`.
- **Checks:** `./mvnw clean verify -Dmodule=journal` (397 unit, 195 IT), `-Dmodule=forum` (196 IT), `-Dmodule=app`,
  `-Dmodule=identity` (one expected-JSON line of `DataExportIT` updated, then green), `spotless:check`; frontend
  `format:check`, `lint`, `typecheck`, `test` (865), `build` (bundle check ok).

Deviations (decided in the run):

- One response shape `TradeShareView` (`id, tradeId, title, status, sharedAt, unsharedAt, thread`) for the share, the
  list and the unshare; `tradeId` is null once the Trade is deleted (`ON DELETE SET NULL (trade_id)`), so the owner
  still sees what was posted.
- A TradingView link among `imageIds` is `400 VALIDATION_FAILED` (file images only); a ticked text without content is
  left out of the post silently.
- `409 TRADE_NOT_CLOSED` reuses `ReviewErrorCode.TRADE_NOT_CLOSED`; `MEMBER_MUTED` is a journal code of the same name as
  the forum's.
- The image `alt` is the readable stage ("At entry"), not the enum value. The stored body is the preview's body plus the
  sanitized image paragraphs; the forum sanitizes it once more (no change) to get its plain text.
- The audit's `after {threadNumber}` is written on unshare (the Thread does not exist yet at share time); the account
  deletion unshares with the actor `system`; audit entries carry no IP.
- The forum's Thread is inserted with `created_by` `system` and the owner as `author_id`; its first post gets no
  Mention processing (the journal escapes every text, so it holds no Mention link).


Phase close: the SPA message of `409 TRADE_NOT_CLOSED` (shared with the Review) now reads "Only a closed trade can be
reviewed or shared. Enter its exits first."
