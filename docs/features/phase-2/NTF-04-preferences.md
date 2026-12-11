# NTF-04 — Preferences

| | |
|---|---|
| Phase | 2 — Community |
| Module | notification (+ frontend) |
| Status | Planned |
| Depends on | NTF-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, NTF-04 |

Slices: A notification · C frontend (`MemberContacts` comes from NTF-01, plan decision 42)

## 1. Goal

A Member chooses, for each notification type, in-app, email, digest or off; every non-account email carries a one-click
unsubscribe link that works without logging in (ADR 0030, ADR 0031).

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/me/notification-preferences` (`listMyNotificationPreferences`) | authenticated | — | `200 [{type, channel, defaultChannel, allowedChannels}]` | `401` |
| PUT | `/api/v1/me/notification-preferences/{type}` (`setMyNotificationPreference`) | authenticated | `{channel}` | `200` the row | `400 VALIDATION_FAILED`, `400 CHANNEL_NOT_ALLOWED`, `401`, `404 NOT_FOUND` (unknown type, or `MODERATION_QUEUE` without the permission) |
| POST | `/api/v1/public/unsubscribe/{token}` (`unsubscribeByToken`) | public, no login | form `List-Unsubscribe=One-Click` or empty body | `200 {}` for every token | — |

## 3. Rules and acceptance criteria

- [ ] Per type: in-app, email, digest, off; one-click unsubscribe link per type in every email (no login needed)
- [ ] Channel decision inside `Notifications.notify` (signature unchanged), by the Member's row or the default of plan decision 10: `IN_APP` row; `EMAIL` row plus a delivery; `DIGEST` row, picked up by the next digest (NTF-05); `OFF` nothing. Defaults: `REPLY_IN_WATCHED` DIGEST, `MENTION` EMAIL, `ANSWER_ACCEPTED`, `REPORT_OUTCOME`, `MODERATION_QUEUE` IN_APP (derived)
- [ ] `NEW_POST` accepts `DIGEST` or `OFF` only (default `DIGEST`) and never has a row; `RULE_ALERT`, `WEEKLY_REVIEW_DUE` are not listed in Phase 2; `MODERATION_QUEUE` is listed only for a token with that permission; any other pair is `400 CHANNEL_NOT_ALLOWED` (derived)
- [ ] Email channel: the address comes from `identity.facade.MemberContacts.emailsOf` in one batched call per `notify` (ADR 0031); no address (not verified, not live, banned) means the row only. The delivery has priority `NOTIFICATION`, template `NOTIFY_<TYPE>` (`REPLY_IN_WATCHED`, `MENTION`, `ANSWER_ACCEPTED`, `REPORT_OUTCOME`, `MODERATION_QUEUE`; variables `title`, `link`, `preferencesUrl`; `unsubscribeUrl` is declared and filled by the sender), `unsubscribe_type` = the notification type, written in the `notify` transaction (derived)
- [ ] (hand-over from NTF-01) `MemberContacts.emailsOf` is NTF-01's; this feature only calls it
- [ ] Unsubscribe scope on a delivery (plan decision 41): migration adds `email_deliveries.unsubscribe_type` (a notification type, `DIGEST` or `NEWSLETTER`) and `unsubscribe_subscriber_id`, both nullable, with a check (`NEWSLETTER` ⇔ subscriber id set); no raw token is ever stored in a delivery or its variables (derived)
- [ ] The email sender, for a due delivery with a scope, first stores a fresh token in a short transaction (256 random bits, only the SHA-256 hash in `unsubscribe_tokens` with the scope: the delivery's `user_id` and type, or its subscriber), then renders with `unsubscribeUrl` = `APP_PUBLIC_URL/unsubscribe#token=<token>` and sends with `List-Unsubscribe: <APP_PUBLIC_URL/api/v1/public/unsubscribe/<token>>` and `List-Unsubscribe-Post: List-Unsubscribe=One-Click`, the SMTP call outside any transaction; a retry issues another token; an `ACCOUNT` email or a delivery without a scope never carries them; tokens have no expiry, are never consumed, and earlier ones of the same scope keep working (ADR 0030 as amended) (derived)
- [ ] `POST …/unsubscribe/{token}` turns off only what the scope names: type scope sets that type's channel to `OFF`; `DIGEST` scope sets every type currently on `DIGEST` to `OFF`; the subscriber scope is accepted and changes nothing yet (hand-over to NTF-07: `newsletter_subscribers` comes with NTF-06 in this same wave, so NTF-07 adds the row → `UNSUBSCRIBED` effect behind the same endpoint). An unknown token changes nothing and answers the same `200 {}`; repeating it is harmless (derived)
- [ ] Request logs and the request-id filter never log the path of `/api/v1/public/unsubscribe/**` beyond its prefix (ADR 0030 point 4); a test reads the captured log (derived)
- [ ] Subscriber `notification.ban-mail-stop` on `identity.user.banned` sets the member's `PENDING` deliveries of every priority except `ACCOUNT` to `DISCARDED`; a second delivery of the event changes nothing (plan decision 34)
- [ ] `notification.account-deletion` also deletes the member's `preferences` and `unsubscribe_tokens`; `NotificationDataExporter` adds the preferences to `notification.json` (plan decision 33) (derived)
- [ ] (hand-over from NTF-01) `notify` gains the channel decision without changing its signature: a test calls the NTF-01 signature unchanged and gets row-only for `IN_APP`, row plus delivery for `EMAIL`, nothing for `OFF`
- [ ] (hand-over to NTF-05, NTF-07) a delivery queued with `unsubscribe_type` `DIGEST` or `NEWSLETTER` (and its subscriber id) gets the headers and the body link from the sender without more code in those features; a test queues one of each and reads the headers in Mailpit's or the fake sender's message

## 4. Data and events

Migration `V202612110900__notification_preferences.sql` (DATABASE §8): `preferences` (`user_id`, `type VARCHAR(32)`, `channel VARCHAR(8)` with `preferences_channel_chk`
`IN_APP/EMAIL/DIGEST/OFF`, `created_at`, `updated_at`; primary key `preferences_pk` (`user_id`, `type`)); `unsubscribe_tokens`
(`token_hash CHAR(64)` primary key, `user_id` NULL, `type VARCHAR(32)` NULL (a notification type or `DIGEST`), `subscriber_id` NULL, `created_at`; check
`unsubscribe_tokens_scope_chk`: user and type, or subscriber; indexes on `user_id` and `subscriber_id`); `ALTER TABLE
notification.email_deliveries` adds `unsubscribe_type VARCHAR(32)` and `unsubscribe_subscriber_id UUID` (both NULL, check
`email_deliveries_unsubscribe_chk`; additive, so the previous image still runs). Java seed migration
`V202612110901__SeedNotifyTemplates` for the five `NOTIFY_*` codes (files under `email-templates/`, codes added to `SeedTemplates.CODES`, plan decision 30).
Subscribes: `identity.user.banned` (`notification.ban-mail-stop`), `identity.user.deleted` (existing). Publishes: none. No new `application.yml` key.

## 5. Security

Preferences are own rows (`user_id = sub`). The public endpoint is anonymous and answers one way for every token, so it cannot tell a valid
token from an invalid one; a leaked token can only switch emails off (ADR 0030); the general request limiter (OPS-05) applies, and the path is
masked in logs. `MemberContacts` is the only reader of addresses and is for notification emails only (ADR 0031). No audit entry (a Member's own
settings), no personal data in logs.

## 6. Frontend

Account group: `/account/preferences` (`features/notifications/pages/PreferencesPage.tsx`): one row per listed type with a select of `allowedChannels`,
saved on change with a confirmation line; NTF-05 and NTF-06 mount their digest-frequency and newsletter settings on this page. Public group:
`/unsubscribe` (`UnsubscribePage`): reads the token from the fragment, removes it from the address bar, shows a button "Unsubscribe from these
emails" and POSTs it; the answer is the same text for every token ("If the link was valid, these emails are now off") plus a link to
`/account/preferences`. Labels and keyboard use on both pages; tests for both.

## 7. Result
