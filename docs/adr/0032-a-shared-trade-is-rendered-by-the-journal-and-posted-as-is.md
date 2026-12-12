# 0032. A shared trade is rendered by the journal and posted by the forum as-is

- Status: Accepted
- Date: 2026-12-11
- Feature: JRN-15

## Context

[ADR 0024](0024-mt5-report-import-and-journal-privacy.md) lets a member share one trade as an anonymised forum thread,
and JRN-15 asks that the member previews "the exact post" first. If the forum built the post from fields it read through
a facade, the preview (journal) and the post (forum) would be two renderings that can drift apart, and the forum would
need to know which journal fields exist. ADR 0024 also leaves open what happens to the thread on unshare and when the
member deletes their account.

## Decision

The journal renders the post once, at share time, and the forum publishes exactly that.

1. On share, the journal builds the title and the body HTML from the anonymised projection (every text escaped, then
   `common.html.HtmlSanitizer` with the forum policy), copies the chosen images, re-encoded, into
   `public/journal/<yyyy>/<uuid>.<ext>`, and stores title, HTML and image keys in `journal.shared_trades.projection`.
   The preview endpoint runs the same rendering without storing anything.
2. The share writes `journal.trade.shared` (payload `shareId`, `userId`). The forum's subscriber `forum.shared-trade`
   reads `journal.facade.SharedTradeView.find(shareId)` (title, HTML, owner, status of the stored projection: the only
   journal data any facade returns) and creates one thread in the System category "Trade reviews" with the owner as
   author and the HTML as its first post, unchanged. It runs outside the forum's trust-level posting limits, as the
   Discussion threads of blog posts do; the journal checks the member's Mute at share time.
3. Unshare writes `journal.trade.unshared`; the forum hides the thread (actor `system`) and the journal deletes the public
   image copies after its commit. Sharing the trade again creates a new Shared trade and a new thread.
4. The account deletion unshares every shared trade of the account before it deletes the journal rows, so a deleted
   member's shared trades are hidden with their images, unlike their other forum threads, which are kept
   ([ADR 0027](0027-a-deleted-account-is-anonymised-not-removed.md)): journal content is the member's personal data.
5. Events carry ids only; the anonymised text travels only through the facade, read by the one subscriber that needs it.

## Consequences

- The preview is the post: one rendering, tested once for the absence of money, sizes, prices and account details.
- The forum holds no knowledge of journal fields; a change of the post's layout is a journal change.
- Editing the trade never changes a posted thread; a correction means unshare and share again.
- Other members' replies in an unshared thread become hidden with it; Moderators can still see the hidden thread but
  never the journal behind it.
