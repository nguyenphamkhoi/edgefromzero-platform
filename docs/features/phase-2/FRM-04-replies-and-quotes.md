# FRM-04 — Replies and quotes

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Done |
| Depends on | FRM-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-04 |

Slices: A forum (+ the quote rule in `common.html`) · C frontend

## 1. Goal

A verified, unmuted Member replies to a Thread or to another Reply, quotes a selection of a post, edits their Reply within
24 hours and deletes it; everyone reads the Replies, 20 to a page.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/forum/threads/{number}/replies` | `FORUM_PARTICIPATE` | `{bodyHtml, replyToNumber?}` | `201 {reply}` | `400 VALIDATION_FAILED`, `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`, `404 REPLY_NOT_FOUND` (target), `409 THREAD_LOCKED` |
| GET | `/api/v1/public/forum/threads/{number}/replies` | public | `page`, `size` (≤ 50, default 20) | `200 {items: [reply], page, size, total}` by `number` | `400`, `404 THREAD_NOT_FOUND` |
| PUT | `/api/v1/forum/threads/{number}/replies/{replyNumber}` | `FORUM_PARTICIPATE` | `{bodyHtml, version}` | `200 {reply}` | `400`, `403 MEMBER_MUTED`, `404 REPLY_NOT_FOUND` (also another member's), `409 EDIT_WINDOW_CLOSED`, `409 CONFLICT` |
| DELETE | `/api/v1/forum/threads/{number}/replies/{replyNumber}` | `FORUM_PARTICIPATE` | — | `204` | `404 REPLY_NOT_FOUND` (also another member's) |

`reply` = `{number, replyToNumber, author, bodyHtml, createdAt, editedAt, deleted}`; a deleted reply keeps `number`,
`replyToNumber`, `createdAt` and `deleted: true` and carries no body or author. Method names: `postReply`,
`listReplies`, `editReply`, `deleteOwnReply`.

## 3. Rules and acceptance criteria

- [x] Reply to the thread or to a reply; quote a selection (quote block with author and link); edit window 24 h; delete own reply (soft, "deleted" placeholder); body sanitized (ADR 0009)
- [x] Reply numbers are per thread, from 1, without gaps from concurrency: the thread row is locked while the number is taken (`unique (thread_id, number)` as the backstop); 20 parallel replies get numbers 1–20 and `reply_count` 20 (derived)
- [x] A reply needs `FORUM_PARTICIPATE` and no active Mute (`403 MEMBER_MUTED`); a `locked` thread answers `409 THREAD_LOCKED` to callers without `FORUM_MODERATE` (the lock itself is set by FRM-08; the test sets the column); a hidden or unknown thread, or a `replyToNumber` that is unknown, deleted, hidden or of another thread, answers `404` (derived)
- [x] Body: FORUM policy, 1–50 000 characters, `body_text` by jsoup; the page lists 20 replies by number, hidden replies left out, deleted ones as placeholders (derived)
- [x] Quote: the sanitizer keeps `blockquote[data-quote]` where `data-quote` is a handle and `data-quote-link` is `/forum/t/<n>/<slug>` with an optional `#reply-<k>`; any other value drops the attribute and leaves a plain blockquote; the quoted text is at most 1 000 characters; a quote inside a quote is flattened (derived)
- [x] `reply_count` is the number of replies neither deleted nor hidden, recomputed in the same transaction; `last_reply_at` is set to the new reply's `created_at`, and the thread list order follows it (derived)
- [x] Edit: the author within `created_at + 24 h` (inclusive, `Clock`), `FORUM_MODERATE` always, then `409 EDIT_WINDOW_CLOSED`; another member gets `404`; the edit sets `edited_at` (the 5-minute rule is FRM-09's); a moderator's edit of another member's reply writes audit `reply.edited` (derived)
- [x] Delete: only the author; sets `deleted_at`, clears `body_html` and `body_text`, recomputes `reply_count`, keeps the number so quotes and `reply_to_id` still resolve; a deleted reply cannot be edited (`404`); moderator deletion is FRM-12's (derived)
- [x] `forum.reply.created` v1 `{threadId, replyId, number, authorId, recipientIds: []}` is written by `OutboxPublisher` in the transaction that creates the reply, never on edit or delete; `recipientIds` stays empty until FRM-10; the outbox row is checked in the test (derived)
- [x] (hand-over from FRM-03) the thread page renders the reply list in its slot, 20 per page, and the count of the thread matches
- [x] `ForumDataExporter` adds the member's replies (thread number, reply number, body text, created); replies of a deleted account stay (plan decision 33) (derived)

## 4. Data and events

DATABASE §6 `replies` (S, V, D): `thread_id` (fk), `number`, `author_id`, `reply_to_id` (fk to `replies`, nullable),
`body_html`, `body_text`, `status` (`VISIBLE`/`HIDDEN`/`PENDING_APPROVAL`), `edited_at`; `unique (thread_id, number)`,
index (`thread_id`, `number`), index (`reply_to_id`), index (`author_id`, `created_at DESC`) where not deleted. Migration
`V202612111300__forum_replies.sql`. Published: `forum.reply.created` (ARCHITECTURE §6.4). Package `forum.reply`.

## 5. Security

`FORUM_PARTICIPATE` and the mute read on every write; the edit and delete checks are data-level (`404` for another member's
reply). Replies pass `HtmlSanitizer` (FORUM policy, `rel="nofollow ugc"` on links). Audit `reply.edited` for moderator
edits (`after {threadNumber, replyNumber}`, no text). The event carries ids only.

## 6. Frontend

Public chunk: `ReplyList` in the thread page's slot (20 per page, `?page=`, anchors `#reply-<number>`, "reply to #n" link,
quote blocks shown with author and link, "This reply was deleted" placeholder, edited marker space for FRM-09). `forum-write`
chunk: the reply composer under the list, "Reply" on each reply, a "Quote" button that appears on a text selection inside a
post and inserts a `blockquote[data-quote]`, edit and delete actions inside the window. Tests: quote insertion, placeholder,
pagination, buttons by ownership.

## 7. Result

Slice A (forum, `common.html`):

- Migration `V202612111300__forum_replies.sql` (`forum.replies`, DATABASE §6). Package `forum.reply`: the `Reply` aggregate
  (`post`, `editRight`, `edit`, `deleteBy`, `answerable`), `ReplyBody`, `ManageReplies` (`postReply`, `editReply`,
  `deleteOwnReply`), `ReadReplies` (`listReplies`), `ReplyExport`, `JdbcReplyStore`, `ReplyController`; error codes
  `REPLY_NOT_FOUND` (404) and `THREAD_LOCKED` (409); `MEMBER_MUTED`, `THREAD_NOT_FOUND` and `EDIT_WINDOW_CLOSED` are
  FRM-03's.
- The number and the count are taken under `ThreadStore.lockVisibleByNumber` (`SELECT … FOR UPDATE`); the thread's
  `reply_count`, `last_reply_at` and `accepted_reply_id` are written by `ThreadStore.updateReplies`, which moves neither the
  thread's `version` nor its "edited" marker (an open edit of the first post stays valid). `Thread.repliesChanged` is the
  new aggregate method; deleting the accepted reply calls `Thread.clearAcceptedAnswer` (hand-over from FRM-03).
- `HtmlSanitizer`: the FORUM policy keeps `blockquote[data-quote][data-quote-link]` by the rule of §3 (ADR 0009 amended).
- `forum.reply.created` v1 through the outbox with `recipientIds: []`; audit `reply.edited`; `ForumDataExporter` adds
  `replies`; `ForumMemberErasure` keeps them (d33).

Slice C (frontend): `ReplyList` (public chunk) in the thread page's reply section, 20 a page with `?page=` (from 1, the
page of `#reply-<n>` when the address names none), anchors, "reply to #n", the deleted placeholder and an "edited" marker;
`QuotablePost` shows "Quote" on a text selection in the first post or a reply; `ReplyComposer` and `ReplyEditDialog` in
the `forum-write` group (`LazyRichTextEditor variant="forum"`); the forum editor keeps the Quote block's attributes
(`QuoteAttributes`); `RichTextView` shows a valid Quote block with "<handle> wrote:" linking to the quoted post;
`shared/richtext/quote.ts` builds the block (text set as text, cut to 1 000 characters). Delete asks for a confirmation.

Checks: `./mvnw clean verify -Dmodule=forum` (154 unit, 59 integration tests) and `-Dmodule=common` green,
`spotless:check` green, `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (427), `build` with
the bundle check green.

Decisions and deviations:

- `reply` also carries `version` (the edit sends it back) and `author` reuses the `ThreadAuthor` schema.
- `page` counts from 0, as the thread list's; `size` 1–50.
- A Quote block over 1 000 characters is refused (`400 VALIDATION_FAILED`) rather than cut by the server; the client cuts
  the selection to 1 000 characters. A blockquote with only one of the two attributes, or an invalid value, keeps neither.
- Delete has no Mute check and no time limit (§2 lists only `404`); the frontend shows Delete on own replies at any time
  and Edit within the window. Delete and edit of a reply need a visible thread (`404 THREAD_NOT_FOUND` otherwise); editing
  does not check the lock (FRM-08's lock stops new replies only).
- `author_id` is `NOT NULL` (a reply is always a Member's; an account deletion keeps the id, d33).
- "reply to #n" and the `#reply-<n>` address go to page ⌈n / 20⌉, which is exact until a reply before it is hidden.
- `EDIT_WINDOW_CLOSED`'s message now speaks of a post (thread or reply).

