# FRM-06 — Reactions

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Done |
| Depends on | FRM-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-06 |

Slices: A forum · C frontend

## 1. Goal

A Member puts one of five Reactions on someone else's Thread or Reply and takes it back; everyone sees the counts, and the
forum can list Threads by Reactions in a period.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/forum/threads/{number}/reactions` | `FORUM_PARTICIPATE` | `{kind}` | `200 {counts, mine}` (toggles: adds or removes) | `400 VALIDATION_FAILED` (unknown kind), `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`, `409 OWN_POST_REACTION` |
| POST | `/api/v1/forum/threads/{number}/replies/{replyNumber}/reactions` | `FORUM_PARTICIPATE` | `{kind}` | `200 {counts, mine}` | `400`, `403 MEMBER_MUTED`, `404 REPLY_NOT_FOUND`, `409 OWN_POST_REACTION` |
| GET | `/api/v1/public/forum/threads?sort=top&period=` | public | the FRM-03 query plus `period` (`week` default, `month`, `year`, `all`) | the FRM-03 page ordered by reactions in the period | `400 VALIDATION_FAILED` |

`kind` is one of `thumbs_up`, `heart`, `target`, `bulb`, `laugh` (the signs 👍 ❤️ 🎯 💡 😂). `counts` =
`{thumbs_up: n, …}` for the post, `mine` = the caller's kinds. Thread and reply reads (FRM-03, FRM-04) gain `reactions:
{counts, mine}` (`mine` empty for guests). Method names: `toggleThreadReaction`, `toggleReplyReaction`.

## 3. Rules and acceptance criteria

- [ ] Fixed set (👍 ❤️ 🎯 💡 😂), one of each per member per post, toggle; counts shown; reactions on own posts refused
- [ ] A post is a thread's first post or a reply; the toggle adds the row when absent and deletes it when present; a member may hold several kinds on one post, each once (derived)
- [ ] Own post (thread or reply with `author_id` = caller): `409 OWN_POST_REACTION`; a system thread (no author) takes reactions; a hidden, deleted or unknown target answers `404`; a locked thread still takes reactions (derived)
- [ ] A reaction is a forum write: a muted member gets `403 MEMBER_MUTED` and a member without `FORUM_PARTICIPATE` is refused (derived)
- [ ] Two simultaneous toggles of the same kind by one member end in one row or none and never in a `500`: the primary key (`target_type`, `target_id`, `user_id`, `kind`) violation is handled; multi-thread test (derived)
- [ ] Counts of a thread page and of a reply page come from one grouped query each, `mine` from one query for the caller; no query per row (derived)
- [ ] (hand-over from FRM-03) `sort=top` lists threads by the number of reactions their posts (first post and replies) received with `created_at` in the period, ties by `last_reply_at`; the period is measured by the reaction's time, with `Clock`; hidden threads are left out; before this feature `sort=top` was refused (derived)
- [ ] Reactions of a deleted account stay (plan decision 33); `ForumDataExporter` adds the member's reactions (target, kind, created) (derived)
- [ ] Tests: toggle on and off, own post, unknown kind, muted, another member's counts unchanged, `top` ordering with a fixed clock across the period edge (derived)

## 4. Data and events

DATABASE §6 `reactions`: (`target_type` `THREAD`/`REPLY`, `target_id`, `user_id`, `kind`) as primary key, `created_at`;
check `kind IN ('thumbs_up','heart','target','bulb','laugh')` and on `target_type` (DATABASE §6 row to name the target
types); index on (`target_type`, `target_id`) and on `created_at`. No foreign key to the target (one table, two parents; the
application checks it). Migration `V202612112300__forum_reactions.sql`. No event: counts are read by query (plan decision
21), and a reaction notification is not in the notification types.

## 5. Security

`FORUM_PARTICIPATE` plus the mute check; the author of the target cannot react, which the data-level check enforces in the
application method. Public reads show counts only, never who reacted. No audit entry (a reaction is not a sensitive
action).

## 6. Frontend

Public chunk: `ReactionBar` under each post (five buttons with counts, pressed state from `mine`, `aria-pressed`, labelled
for screen readers, disabled with a tooltip on own posts and for guests, who are sent to login), a "Top" tab with a period
select on the category and forum lists. Reactions update optimistically and roll back on an error; TanStack Query keys are
invalidated for the thread. Tests: toggle, own-post disabled, top tab request.

## 7. Result

Slice A (forum):

- Migration `V202612112300__forum_reactions.sql` (`forum.reactions`, DATABASE §6). Package `forum.reaction`: domain
  `Reaction` (`on` refuses the post's author; a system thread, author null, takes Reactions), `ReactionKind` (the five
  codes), `ReactionTarget` (`THREAD`/`REPLY`); `ManageReactions` (`toggleThreadReaction`, `toggleReplyReaction`:
  `FORUM_PARTICIPATE`, then `ForumWriters` for the Mute, then the visible target, then the own-post check),
  `PostReactions` (the Reactions of a thread page and of a reply page: one grouped count query, one query for the
  caller's kinds, none for a guest or an empty page), `ReactionExport`, `JdbcReactionStore`, `ReactionController`; error
  code `OWN_POST_REACTION` (409); `MEMBER_MUTED`, `THREAD_NOT_FOUND` and `REPLY_NOT_FOUND` are FRM-03's and FRM-04's.
- A toggle deletes the row by its key and, when nothing was deleted, inserts it with `ON CONFLICT ON CONSTRAINT
  reactions_pkey DO NOTHING`: simultaneous toggles of one kind end in one row or none, never in an error (multi-thread
  test). The answer is `{counts, mine}` of the post after the toggle.
- Reads: `ThreadView` and `ReplyView` gain `reactions: {counts, mine}` (`ReactionsView`, `counts` a `ReactionCounts`
  record whose fields are the five codes); the public `getThread` and `listReplies` read the caller from an optional
  bearer token for `mine` (empty for guests). `editThread` and `editReply` answer the same Reactions (the frontend writes
  the edit's answer into the thread cache); a new reply and a deleted reply show none.
- (hand-over from FRM-03) `sort=top` with `period` (`week` default, `month`, `year`, `all`): `ThreadStore.ListFilter`
  gains `top` (`TopReactions(since)`, a two-argument constructor keeps the earlier callers), and `JdbcThreadStore` ranks by
  a `WITH top_reactions` count over the period, ties by `last_reply_at`, then number. `ReadThreads` takes the period start
  from the `Clock`.
- `ForumDataExporter` adds `reactions` (target type, thread number, reply number or null, kind, created, oldest first);
  `ForumMemberErasure` keeps them (d33). No event, no audit entry.

Checks: `./mvnw clean verify -Dmodule=forum` (172 unit, 73 integration tests, `ReactionsIT` 14) green, `spotless:check`
green, `sh scripts/gen-api.sh` (`api.ts` regenerated), `errorMessages.ts` + `OWN_POST_REACTION`. Frontend `typecheck`
fails only in `features/forum/testData.ts` (the thread and reply fixtures lack the new required `reactions`), left to
slice C.

Slice C (frontend):

- `features/forum/reactions.ts`: the five kinds in the set's order (sign and screen-reader name), the Top periods,
  `threadPeriod` (an unknown `?period=` reads as `week`) and `toggled` (the optimistic answer). `types.ts` gains
  `Reactions`, `ReactionKind`, `ThreadPeriod`; the test fixtures a `reactions()` default.
- `api.ts`: `useToggleThreadReaction`, `useToggleReplyReaction` (one `useToggleReaction`): `onMutate` cancels the
  thread's queries, keeps a snapshot of the thread and its reply pages and writes `toggled`; `onError` puts the snapshot
  back; `onSuccess` writes the server's `{counts, mine}`; `onSettled` invalidates `forumKeys.thread(number)` (the thread
  and its reply pages). `useThreads` sends `period` only with `sort=top`.
- `components/ReactionBar.tsx` (public chunk): five buttons with sign and count, `aria-pressed` from `mine`,
  `aria-label` "<name>, <n> reactions", a `group` named "Reactions"; on the member's own post, and for a signed-in member
  without `FORUM_PARTICIPATE`, disabled with a tooltip and the reason as the buttons' accessible description; the error
  of a refused toggle (`MEMBER_MUTED`, `OWN_POST_REACTION`, …) shows under the bar after the rollback. `ThreadPage` puts
  it in the first post's action row, `ReplyList` in each reply's (none on a deleted reply's placeholder).
- `CategoryPage`: a third tab Top (`?sort=top`) with a period select (This week, This month, This year, All time;
  `?period=` left out for `week`), shown only on that tab.
- Tests: `reactions.test.ts` (toggle on and off, period fallback), `ThreadReactions.test.tsx` (optimistic toggle and the
  request, rollback with the error, reply endpoint, own post disabled with its tooltip, guest sent to login),
  `CategoryPage.test.tsx` (Top tab request, period change, Top read from the address); `ThreadReplies.test.tsx`'s guest
  test now looks for no Reply button (guests see the Reaction buttons).

Checks (slice C): `corepack pnpm install --frozen-lockfile`, `format:check`, `lint`, `typecheck` green; `test` 77 files,
454 tests green; `build` green with the bundle check.

Decisions and deviations:

- No separate index on (`target_type`, `target_id`): the primary key (`target_type`, `target_id`, `user_id`, `kind`) starts
  with those columns and serves the per-target reads; a second index would only cost writes.
- Periods are rolling windows from the request's `Clock` instant: `week` 7 days, `month` 30 days, `year` 365 days, `all`
  no bound; the bound is inclusive (`created_at >= since`). An unknown `period` is `400` with every `sort`, and `period` is
  ignored by `latest` and `unanswered`.
- `top` counts Reactions on the first post and on replies neither deleted nor hidden (a hidden or deleted post is not a
  post anyone sees); threads with no Reaction in the period are listed after the others, by newest activity.
- `counts` is a record with the five codes as fields (`{thumbs_up: n, …}`, every kind present, 0 when none) rather than a
  map, so the generated type is exact; `mine` lists the caller's kinds in the set's fixed order.
- An unknown thread on the reply endpoint is `404 THREAD_NOT_FOUND` (as FRM-04's endpoints), an unknown, deleted or hidden
  reply `404 REPLY_NOT_FOUND`.
- A Glossary entry **Top** names the list tab.
- A guest's Reaction buttons are not disabled: a disabled button cannot send anyone to login, so a guest's press goes to
  `/login?next=<the thread address>` and the tooltip says "Log in to react."; the buttons are disabled (with the tooltip)
  on the member's own post and for a member who cannot write yet (email not verified).
- antd 6 no longer wraps a disabled button for its tooltip, so each button sits in a `span` that carries the tooltip.
- The Top tab is on the Category list only: `/forum` (FRM-01) lists Categories, not threads, so it has no tab to add;
  the tag list of FRM-02 can take the same `sort`/`period` parameters.
- After a toggle only the thread's keys are invalidated (as the spec says), not the Top lists; they refresh on their
  next load.

Integration notes (merge into the forum group branch after FRM-07 and FRM-08):

- `ThreadView` is `…, version, acceptedAnswer, hidden, reactions` and `ReplyView` `…, version, hidden, reactions`.
  `AcceptedAnswerViews.full(thread, category, viewerId)` now also fills the first post's Reactions, so every
  `ThreadView` answer (read, edit, accept answer, the FRM-08 moderation actions) carries them, with `mine` for the caller;
  FRM-08's `hideReply`/`restoreReply` answer the Reply's Reactions too. `ManageThreads` no longer takes `PostReactions`.
- `getThread(number, viewerId, moderator)` and `listReplies(number, page, size, viewerId, moderator)`: the public reads take
  both the viewer (for `mine`) and FRM-08's Moderator flag from the optional bearer token.
- The `top` list does not put pinned Threads first: FRM-08 pins order the `latest` list only, so `top` ranks by Reactions
  alone (`pinOrder` is empty for `unanswered` and `top`).

Integration notes (onto the forum group branch with FRM-10, CMS-09, OPS-12, CMS-04/06/13/14/15 from `feat/phase-2/build`):

- `ForumDataExporter` takes `ThreadExport`, `ReplyExport`, FRM-10's `SubscriptionExport` and `ReactionExport`; the export
  is `{threads, replies, subscriptions, settings, reactions}`. `ManageReplies` takes FRM-10's `Subscriptions` and
  `RecipientPicker` and FRM-06's `PostReactions`; `ManageThreads` keeps FRM-10's `Subscriptions` and builds its
  `AcceptedAnswerViews` with `PostReactions`. Tests updated for both constructors.
- CMS-09's forum search (`ThreadSearch`) and OPS-12's Open Graph pages answer their own records, not `ThreadView`, so
  they carry no Reactions; both keep hidden Threads out as before, and `top` leaves hidden Threads and hidden or deleted
  Replies out of its ranking.
- Frontend: the thread page shows FRM-10's `WatchControl` and the first post's `ThreadReactionBar`; the Category page
  keeps its `WatchControl` beside the Latest, Unanswered and Top tabs. `api.ts` regenerated with `sh scripts/gen-api.sh`.
- Checks on the branch: `./mvnw clean verify -Dmodule=forum` (239 unit, 132 integration tests) green, `spotless:check`
  green; frontend `format:check`, `lint`, `typecheck`, `test` (111 files, 632 tests), `build` with the bundle check
  green.
