# FRM-10 — Subscriptions

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ notification, frontend) |
| Status | Done |
| Depends on | FRM-04, NTF-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-10 |

Slices: A forum · B notification · C frontend

## 1. Goal

A Member watches a thread or a category (or mutes it), can have the threads they write in watched automatically, and is told in the bell
(or by the channel they chose) of replies in what they watch, never of their own.

## 2. API

Authenticated, `FORUM_PARTICIPATE` (a verified email; a Mute does not block it, watching is not posting).

| Method | Path | Request | Success | Errors (`code`) |
|---|---|---|---|---|
| GET | `/api/v1/forum/threads/{number}/subscription` (`getMyThreadSubscription`) | — | `200 {level, inherited}` (effective level; `inherited` true when it comes from the category or the default) | `401`, `404 NOT_FOUND` |
| PUT | `/api/v1/forum/threads/{number}/subscription` (`setMyThreadSubscription`) | `{level: WATCHING\|NORMAL\|MUTED}` | `200 {level, inherited}` | `400 VALIDATION_FAILED`, `403`, `404` |
| DELETE | `/api/v1/forum/threads/{number}/subscription` (`clearMyThreadSubscription`) | — | `204` (back to inheriting) | `403`, `404` |
| GET/PUT/DELETE | `/api/v1/forum/categories/{slug}/subscription` (`get/set/clearMyCategorySubscription`) | as above | as above | as above, `404` for an unknown category |
| GET, PUT | `/api/v1/me/forum-settings` (`getMyForumSettings`, `setMyForumSettings`) | `{autoWatch}` | `200 {autoWatch}` | `400`, `401` |

## 3. Rules and acceptance criteria

- [x] Watch a thread or a category (watching / normal / muted); auto-watch threads one creates or replies to (setting); `forum.reply.created` notifies watchers except the author
- [x] Effective level of a thread for a Member: their thread row, else their category row, else `NORMAL`; a row `NORMAL` on a thread overrides a category `WATCHING` (derived)
- [x] Auto-watch (`member_settings.auto_watch`, default on): creating a thread or posting a reply sets the thread to `WATCHING` in the same transaction, only when the Member has no row for that thread (an explicit `NORMAL` or `MUTED` is kept) (derived)
- [x] `recipientIds` of `forum.reply.created` (plan decision 19) = Members whose effective level is `WATCHING` (thread row `WATCHING`, or no thread row and category row `WATCHING`), minus the reply's author, minus `MUTED` levels, minus the Members mentioned in that reply; a Member counted once however many rows apply. `RecipientPicker` takes the mentioned ids as a parameter (empty until FRM-05 passes them) (derived)
- [x] The event is published in the reply's transaction (`OutboxPublisher`); a hidden or pending-approval reply publishes none (FRM-14 publishes it on approval); payload is ids only (`threadId`, `replyId`, `number`, `authorId`, `recipientIds`) (derived)
- [x] (hand-over to CMS-08, wave 6) `Subscriptions.watch(userId, threadId)` is an application method inside the forum module that sets `WATCHING` only when the Member has no row for the thread, callable without a token (the subscriber's system context); unit and integration tests here, CMS-08 calls it for the post's author (plan decisions 18, 39)
- [x] (hand-over to FRM-05) `RecipientPicker` takes the mentioned ids as a parameter and FRM-04's reply path passes an empty set; a test with a non-empty set shows they leave `recipientIds` (plan decisions 19, 53)
- [x] Notification subscriber `notification.watched-reply` (slice B) on `forum.reply.created`: calls `Notifications.notify(recipientIds, REPLY_IN_WATCHED, title, link, eventId)` with title "<author display name> replied in <thread title>" and link `/forum/t/<n>/<slug>#reply-<number>` from one `ThreadDirectory` and one `MemberDirectory` call; empty `recipientIds` → nothing; a thread no longer visible → nothing; a second delivery writes no more rows (derived)
- [x] Subscriptions are deleted by `forum.account-deletion` (FRM-03's subscriber gains this, plan decision 33) and exported in `forum.json` with the target and level; `member_settings` likewise (derived)
- [x] (hand-over from FRM-04) `forum.reply.created` already exists with empty `recipientIds`; a test publishes a reply with two watchers, the author, a muted watcher and a category watcher and asserts the exact set; an existing FRM-04 test with no watchers still passes
- [x] (hand-over from NTF-04) a watcher whose `REPLY_IN_WATCHED` channel is `EMAIL` gets a delivery with `List-Unsubscribe`, one on `OFF` gets nothing, the default `DIGEST` gets a row only (an integration test over the two modules through the event)

## 4. Data and events

Migration `V202612120100__forum_subscriptions.sql` (DATABASE §6): `subscriptions` (`user_id`, `target_type` `THREAD`/`CATEGORY`, `target_id`, `level` with checks, `created_at`, `updated_at`; primary key
`subscriptions_pk`; index `subscriptions_target_idx` (`target_type`, `target_id`, `level`) for the watcher lookup); `member_settings` (`user_id` primary key, `auto_watch BOOLEAN NOT NULL DEFAULT true`,
`updated_at`; DATABASE §6 row). Publishes `forum.reply.created` (v1, `recipientIds` filled; ARCHITECTURE §6.4 row exists), subscribed by `notification.watched-reply`.
Gives CMS-08 an in-module `Subscriptions.watch(userId, threadId)` for the post author.

## 5. Security

Own rows only (`user_id = sub`, so another Member's subscription is never reachable); a thread that is hidden or pending is `404` for others. The event holds ids, no address and no text; addresses are read by
notification through `MemberContacts` (ADR 0031). No audit entry (a Member's own setting). The general request limiter applies.

## 6. Frontend

`features/forum` (`api.ts` hooks, `components/WatchControl.tsx`): a select "Watching / Normal / Muted" (with "inherits from the category" text) on the thread page and on `/forum/c/<slug>`, visible to a logged-in Member only,
optimistic update with rollback on error; `AutoWatchSetting` (a checkbox) mounted on `/account/preferences` (NTF-04, account group). The control is in the `public` chunk (no editor code). Tests for the control and the setting.

## 7. Result

Slice A (forum):

- Migration `V202612120100__forum_subscriptions.sql` (`forum.subscriptions`, `forum.member_settings`, DATABASE §6).
  Package `forum.subscription`: `WatchLevel`, `TargetType`, `EffectiveLevel` (thread row, else category row, else
  `NORMAL`); `Subscriptions` (`watch(userId, threadId)`: `WATCHING` only without a row, no permission, joins the caller's
  transaction; `autoWatch`), `RecipientPicker.recipientsOf(threadId, categoryId, authorId, mentionedIds)` (sorted, each
  member once), `MySubscriptions` (the six thread and category endpoints), `ForumSettings` (`/api/v1/me/forum-settings`),
  `SubscriptionExport`, `JdbcSubscriptionStore`, `SubscriptionController`.
- `ManageThreads.startThread` and `ManageReplies.postReply` call `Subscriptions.autoWatch` in their transaction;
  `postReply` publishes `forum.reply.created` with `recipientIds` from `RecipientPicker` (mentioned ids `Set.of()` until
  FRM-05). `ForumMemberErasure` deletes the member's subscriptions and settings; `ForumDataExporter` adds
  `subscriptions` (target type, thread number or category slug, level, last change) and `settings` (`autoWatch`).

Slice B (notification): `WatchedReplyNotifications.replyCreated` (one `ThreadDirectory.byId`, one `MemberDirectory.find`,
then `Notifications.notify(…, REPLY_IN_WATCHED, …)`), subscriber `notification.watched-reply` (`WatchedReplySubscriber`,
transactional with its inbox row).

Slice C (frontend): `useMySubscription`, `useSetMySubscription` (optimistic with rollback; `null` clears the row),
`useMyForumSettings`, `useSetMyForumSettings` with `subscriptionKeys`; `WatchControl` (public chunk, shown with
`FORUM_PARTICIPATE` only) under the thread header and the category title, with the "inherits from the category" / "the
default level" note and a reset link that sends the `DELETE`; `AutoWatchSetting` on `/account/preferences` after the
newsletter section (d58). No new error code.

Checks: `./mvnw clean verify -Dmodule=forum` (174 unit, 78 integration tests) and `-Dmodule=notification` (180 unit, 102
integration tests) green, `spotless:check` green, `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`,
`test` (528), `build` with the bundle check green.

Decisions and deviations:

- Reading a level (`getMyThreadSubscription`, `getMyCategorySubscription`) needs a signed-in account only, as §2's error
  column lists no `403`; setting and clearing need `FORUM_PARTICIPATE`; a Mute blocks none of them. The settings
  endpoints take any signed-in account (`/api/v1/me/**`). A `DELETE` without a row is `204` too.
- A category is found by slug among `CategoryStore.findAll()` (as FRM-03's list does), so FRM-01's store is unchanged.
- The "hidden or pending reply publishes none" rule has no code path yet: every reply is `VISIBLE` when posted until
  FRM-14, which skips the event for a pending reply and computes the recipients through `RecipientPicker` on approval.
- FRM-04's `RepliesIT` test of the event now expects the thread's author in `recipientIds` (Auto-watch made them
  Watching when they started the thread); the case with no watchers is `ManageRepliesTest` and `SubscriptionsTest`.
- A reply author unknown to `MemberDirectory` (a deleted account) is named "Someone" in the title.
- The two-module test (`WatchedReplyIT`) asserts the `EMAIL` watcher's delivery by its `NOTIFY_REPLY_IN_WATCHED` template
  and its `REPLY_IN_WATCHED` unsubscribe scope, which is what gives the sent email `List-Unsubscribe` (NTF-04's
  `NotificationPreferencesIT` sends a scoped delivery and checks the headers); it runs no send round, whose daily cap
  and pending rows other test classes share.
