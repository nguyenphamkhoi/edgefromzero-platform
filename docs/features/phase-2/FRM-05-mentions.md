# FRM-05 — @mentions

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ identity, notification, frontend) |
| Status | Done |
| Depends on | FRM-04, NTF-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-05 |

Slices: A forum (+ the profile-link rule in `common.html`) · B identity · B2 notification · C frontend

## 1. Goal

A Member writing a Thread or Reply types `@` and picks a Member; the saved post links that handle to the profile and the
mentioned Member is told, by the channel they chose.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/members?prefix=` (identity) | public | `prefix` 2–20 characters of `[a-z0-9_]` | `200 [{handle, displayName, avatarUrl}]`, at most 8, by handle, `ACTIVE` accounts only, `Cache-Control: no-store` | `400 VALIDATION_FAILED` |

Mentions are read from the body of `POST`/`PUT` on threads (FRM-03) and replies (FRM-04); no new write endpoint. Method name:
`suggestMembers`. Identity facade: `MemberDirectory.findByHandles(Set<String>)` → handle, id, display name, avatar.

## 3. Rules and acceptance criteria

- [x] `@handle` autocomplete; a mention of an existing member becomes a profile link and publishes `forum.member.mentioned` (at most 10 per post; no self-mention notification)
- [x] After sanitizing, the server finds `@handle` tokens in text nodes (regex `(?<![\w@])@([A-Za-z0-9_]{3,20})\b`, handle matched in lower case) outside `code`, `pre` and `a`; each handle that `findByHandles` returns becomes `<a data-mention href="/members/<handle>">@handle</a>`; unknown handles and e-mail addresses stay text (derived)
- [x] Links are made by the server only: existing `a[data-mention]` anchors in a submitted body are unwrapped to text first and re-resolved, so a forged anchor cannot name a member who is not mentioned; the FORUM policy of `HtmlSanitizer` allows the relative `/members/<handle>` href only together with `data-mention` (derived)
- [x] At most 10 distinct members per post: the first 10 in document order are linked and recorded, later ones stay plain text without an error; a repeated handle counts once (derived)
- [x] The author's own handle is linked but never in `mentionedUserIds`; a member who set the thread (or, without a thread row, its category) to Muted is left out too (FRM-10's subscriptions, thread row first); with nobody left no event is published (derived)
- [x] `forum.member.mentioned` v1 `{threadId, replyId (null for a first post), authorId, mentionedUserIds}` is published once per post in the transaction that saves it; on an edit only members not yet in `mentions` are recorded and published, removed ones lose their row (derived)
- [x] Members mentioned in a reply are removed from that reply's `forum.reply.created` `recipientIds`, because they get `MENTION` instead (plan decision 19; FRM-10 is built earlier and cannot know the mentions, so this feature adds the subtraction) (derived)
- [x] (hand-over from NTF-04) the subscriber `notification.mention` calls `Notifications.notify` with type `MENTION` for each recipient, title "<display name> mentioned you in <thread title>" and the link to the post, built through `ThreadDirectory.byId` and `MemberDirectory`; default channel email, in-app row otherwise; the same event delivered twice creates one notification per member (derived)
- [x] `GET /api/v1/public/members?prefix=` matches handle prefixes case-insensitively, returns `ACTIVE` accounts only (no pending, banned or deleted ones), and refuses a prefix shorter than 2 characters (derived)
- [x] Tests: sanitizer cases (code block, link text, e-mail, forged anchor, unknown handle, 11 mentions), self-mention, edit adding and removing a mention, event twice, autocomplete endpoint five cases (derived)

## 4. Data and events

DATABASE §6 `mentions` is keyed (`reply_id`, `mentioned_user_id`), which has no place for a first post: this feature
creates it as `target_type` (`THREAD`/`REPLY`), `target_id`, `mentioned_user_id`, `created_at`, primary key of the three,
index on `mentioned_user_id` (DATABASE §6 row to be amended). Migration `V202612121000__forum_mentions.sql`. Package
`forum.mention`. Published: `forum.member.mentioned` (ARCHITECTURE §6.4: the catalog payload needs `replyNumber` so the
subscriber can link `#reply-<n>`; add it). Subscribed by notification (`notification.mention`).

## 5. Security

The autocomplete is public but returns only handles that the public profile already shows; it is limited by the request
rate limiter and never returns e-mail addresses or ids. Mention links come from server-side lookups, never from the client's
HTML. A banned or muted author's mention follows the same write checks as the post. The event holds ids only.

## 6. Frontend

`forum-write` chunk: the `@` suggestion list in `RichTextEditor variant="forum"` (TipTap's official suggestion package,
plan decision 5), debounced query of 200 ms, an ARIA listbox with arrow keys, Enter and Escape, no request below 2
characters. Public chunk: `RichTextView` shows `a[data-mention]` as a normal link. Tests: the list opens on `@`, keyboard
selection, no request for one character.

## 7. Result

Slice A (common + forum):

- `common.html`: the FORUM policy of `HtmlSanitizer` keeps `a[data-mention]` and its relative `/members/<handle>` href
  only together (any other relative href is dropped, a `data-mention` on another link is removed); `MentionMarkup`
  finds the handles (`handlesIn`, document order, lower case, outside `code`, `pre` and `a`, existing mention anchors
  unwrapped first) and writes the links (`link`), its output still a fixed point of the sanitizer.
- Migration `V202612121000__forum_mentions.sql` (`forum.mentions`, DATABASE §6). Package `forum.mention`: `MentionTarget`,
  `MentionRules` (the first 10 known handles, the change against the recorded rows), `Mentions` (`link(SanitizedHtml)` →
  `LinkedBody` with one `findByHandles` call per 50 handles until 10 are known; `record(MentionedPost, linkedIds)`
  deletes removed rows, inserts new ones, drops Muted members through `RecipientPicker.notMuted` and publishes
  `forum.member.mentioned` v1 when someone new is left), `JdbcMentionStore`. `ManageThreads` (start, edit) and
  `ManageReplies` (post, edit) link and record in their transaction; `postReply` passes the mentioned ids to
  `RecipientPicker.recipientsOf`. `SubscriptionStore.mutedAmong` (thread row first, then the category row);
  `ForumMemberErasure` deletes the account's `mentions` rows.

Slice B (identity): `MemberDirectory.findByHandles(Set<String>)` → `Map<String, Member>` (live accounts, banned and
muted ones too, at most 500 handles); package `identity.suggestion` with `GET /api/v1/public/members?prefix=`
(`suggestMembers`, `MemberSuggestions`, `JdbcMemberSuggestionStore`: `ACTIVE`, no active Ban, `LIKE` with `_` escaped,
by handle, at most 8, `Cache-Control: no-store`, no id or e-mail).

Slice B2 (notification): `MentionNotifications.mentioned` (one `ThreadDirectory.byId`, one `MemberDirectory.find`, then
`Notifications.notify(…, MENTION, …)` per member, the author left out), subscriber `notification.mention`
(`MentionSubscriber`, transactional with its inbox row).

Slice C (frontend): `@tiptap/suggestion` 3.35.2 (pinned, editor chunk only, plan decision 5); `mentions.ts`
(`mentionSuggestion` extension: `@`, at least 2 characters, 200 ms debounce, inserts `@handle ` as text;
`MentionChannel`) and `MentionList.tsx` (ARIA listbox, arrow keys, Enter or Tab, Escape, `aria-activedescendant` on the
editing area); `RichTextEditor` takes an optional `suggestMembers`, which `ThreadFields` and `ReplyBodyField` pass from
`useMemberSuggestions` (`features/profile/api.ts`, `fetchQuery` cached a minute per prefix). `RichTextView` renders
`a[data-mention]` with a `/members/<handle>` href as a link. No new error code.

Checks: `./mvnw clean verify` with `-Dmodule=forum` (213 unit, 106 integration tests), `identity` (628, 215),
`notification` (237, 133), `common` (189, 38), `app` (58, 37), `content` (277, 187), `admin` (103, 27) green;
`spotless:check` green; `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (646), `build`
with the bundle check green.

Decisions and deviations:

- The author's own handle is linked and counts toward the 10 linked handles, but never gets a `mentions` row or a
  notification.
- A member who muted the thread (or its category) gets a `mentions` row but is left out of the event, so a later edit
  does not tell them either.
- On a Moderator's edit the event's `authorId` is the post's author, so the title names who wrote the mention.
- The link text is the canonical lower-case handle (`@Ada` becomes `@ada`); mention links carry the FORUM policy's
  `rel` like every forum link.
- The autocomplete lives in its own package (`identity.suggestion`), not in `PublicMemberController`, so the profile's
  web-slice test stays untouched. A missing `prefix` answers `400 MALFORMED_REQUEST` (the global handler); a short or
  invalid one `400 VALIDATION_FAILED`.
- `findByHandles` answers the existing `Member` record keyed by handle; no index for the handle prefix search was
  added (a `text_pattern_ops` index can follow if the member count makes the search slow).
- Adding `@tiptap/suggestion` made the lockfile list `@floating-ui/dom` (already present through antd) as a regular
  dependency.
- `Mentions.record` is the one call FRM-14 holds back for a pending-approval post (d53); FRM-13 uses `findByHandles`
  (d54).
- Docs to apply (orchestrator; a shared row): ARCHITECTURE §6.4 `identity.user.deleted`, forum part, gains "FRM-05: the
  account's `mentions` rows deleted".
