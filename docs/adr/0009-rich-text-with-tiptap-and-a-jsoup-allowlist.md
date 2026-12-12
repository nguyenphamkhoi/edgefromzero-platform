# 0009. Rich text: TipTap in the browser, a jsoup allowlist on the server, YouTube as a placeholder

- Status: Accepted
- Date: 2026-12-06
- Feature: CMS-01, FRM-03

## Context

Posts (by Authors) and forum threads and replies (by any Member) are formatted text shown to every visitor. Stored HTML
that can carry a script, an event attribute or a foreign iframe would let one account run code in every reader's browser.
The old blog's rules add: YouTube loads only on click, and code blocks have a copy button. EduMng settled the same question
in its ADR 0008.

## Decision

- **Editor:** TipTap (`@tiptap/react`, `@tiptap/pm`, `@tiptap/starter-kit`, link and image extensions, versions pinned) in
  one `RichTextEditor`, loaded only in the editor chunks. A small custom node inserts a YouTube placeholder from a pasted
  link. Members' editor in the forum has no image upload until trust level 1 and no YouTube until trust level 2.
- **Sanitizer:** one `HtmlSanitizer` in `common.html` (jsoup `Safelist`) runs on every create and update; reads never
  sanitize again. Allowed: `p h2 h3 h4 strong em u s ul ol li blockquote code pre br hr table thead tbody tr th td a img`
  and `div[data-youtube-id]`, `div[data-callout]`; `pre > code[class=language-*]`. `a[href]` http, https, mailto only, with
  `rel="noopener noreferrer nofollow ugc"` added for forum content. `img[src]` only under `/media/` (own uploads). No
  `style`, no `class` except the code language, no `on*`, no iframe at all. Body limit: posts 300 000 characters, forum
  50 000.
- **YouTube:** stored as `<div data-youtube-id="<11 chars>"></div>`, the id validated; `RichTextView` renders it as
  `YouTubeLite` (thumbnail, iframe from `youtube-nocookie.com` created on click).
- **Callouts:** `<div data-callout="note|warning|tip">` (the old blog's `> **Note:**` blockquotes are imported as this).
- **Quote blocks (FRM-04, FORUM policy only):** `<blockquote data-quote="<handle>" data-quote-link="/forum/t/<n>/<slug>">`,
  the link optionally ending in `#reply-<k>`; any other value of either attribute drops both (a plain blockquote), a
  blockquote inside a Quote block is unwrapped, and a Quote block over 1 000 characters of text is refused with
  `400 VALIDATION_FAILED`. `RichTextView` shows the author with a link to the quoted post.
- **Code blocks:** `RichTextView` adds the copy button; no syntax colours until a highlighting library is approved.

## Consequences

- One sanitizer and one renderer for posts, threads, replies and shared trades.
- A new tag or attribute is a security change to `HtmlSanitizer` and its XSS test list.
- Imported posts that relied on Shiki colours lose them until a highlighter is approved (WAITING_ON_USER).
