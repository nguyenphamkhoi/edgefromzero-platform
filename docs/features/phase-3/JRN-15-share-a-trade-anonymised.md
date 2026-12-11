# JRN-15 — Share a trade anonymised

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ forum, frontend) |
| Status | Planned |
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

- [ ] ADR 0024: choose fields and images, preview the exact post (no money amounts, sizes, prices, account names or numbers), post to the "Trade reviews" category as the owner; the shared copy does not change when the trade is edited; unshare hides the thread
- [ ] Only a `CLOSED` trade (`409 TRADE_NOT_CLOSED`); at most one `SHARED` share per trade (`409 TRADE_ALREADY_SHARED`, partial unique index `shared_trades_trade_shared_uq`); a re-share after unsharing is a new share and a new thread (decision 28, derived)
- [ ] The post (decision 29) always holds: the instrument symbol, direction, the trade's timeframe if set, the setup name if set, entry and exit days (`yyyy-MM-dd` in the member's time zone), the R-multiple if set; plus the ticked texts and images (≤ 6, file images only). Never money (results, commission, swap, initial risk, balance), sizes, prices (entry, exits, SL, TP, planned values), account names, brokers, login data, mistakes or their costs, tags; a test serialises the projection and asserts its key set and that none of the trade's price, size or money values appears in the HTML (derived)
- [ ] The title is `<SYMBOL> <long|short>` + ` · <setup>` + ` · <±R.RR>R` when set (10–120 characters, padded with " trade review" when shorter); the body is HTML built by the journal with every text escaped and the texts' line breaks kept, passed through `common.html.HtmlSanitizer` with the forum policy; the images are copied, re-encoded, to `public/journal/<yyyy>/<uuid>.<ext>` at share time and appended to the body as `<img src="/media/journal/…" alt="<stage>">`; the preview's `bodyHtml` is exactly the posted body without those image elements, and the preview shows the chosen images from the private originals; the page says free text is posted as written (decision 28, derived)
- [ ] Sharing needs `JOURNAL_USE` and `FORUM_PARTICIPATE`; a member with an active Mute (`identity.facade.MemberDirectory.find`) → `403 MEMBER_MUTED` (derived)
- [ ] The share writes `shared_trades` (status `SHARED`, `projection` with title, body, image keys), the audit entry `trade.shared` and `journal.trade.shared` (v1, payload `shareId`, `userId`) in one transaction; the image copies are written before the commit and removed if it rolls back (derived)
- [ ] `journal.facade.SharedTradeView.find(shareId)` → `{shareId, ownerId, title, bodyHtml, status}` of the stored projection only; it is the one facade method that returns journal data and returns nothing else (B7, a test per method) (derived)
- [ ] B forum: migration seeds the System category "Trade reviews" (`TRADE_REVIEWS`, slug `trade-reviews`, `who_can_start STAFF`, not Q&A, fixed id `0193b5a0-0000-7000-8000-000000000002`) and creates `shared_trade_threads`; subscriber `forum.shared-trade` on `journal.trade.shared` reads `SharedTradeView`, creates one thread in that category with the owner as author and the HTML as the first post (no trust-level limits, Auto-watch as the owner's setting; `ON CONFLICT (share_id) DO NOTHING`), and does nothing when the share is no longer `SHARED`; on `journal.trade.unshared` it hides the thread with FRM-08's hide, actor `system`, reason "Unshared by the author"; both inbox-checked and idempotent; `forum.facade.SharedTradeThreads.threadsOf(Set<UUID> shareIds)` → number and slug of visible threads (derived)
- [ ] The shared copy is fixed: editing, re-reviewing or deleting the trade changes nothing in the thread; deleting the trade unshares its share first (derived)
- [ ] Unshare: status `UNSHARED`, `unshared_at`, audit `trade.unshared`, `journal.trade.unshared` (v1, `shareId`, `userId`) in one transaction; the public image copies are deleted after the commit; a guest then gets `404` for the thread and the image URLs (derived)
- [ ] (hand-over to JRN-01's deletion) `journal.account-deletion` unshares every `SHARED` share (events written) before deleting the member's rows (decision 32) (derived)
- [ ] Another member's trade, image or share → `404`, also for an Administrator's token; shares (projection, status, times) are in the data export (derived)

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
