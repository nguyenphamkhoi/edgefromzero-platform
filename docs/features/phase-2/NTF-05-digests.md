# NTF-05 — Digests

| | |
|---|---|
| Phase | 2 — Community |
| Module | notification (+ identity, frontend) |
| Status | Done |
| Depends on | NTF-04, FRM-10 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, NTF-05 |

Slices: A notification · B identity (one paging read, see the first derived criterion) · C frontend

## 1. Goal

A Member who chose digests gets one daily or weekly email with the watched-thread notifications and the new posts of the
period, and no email when nothing happened.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/me/digest-settings` (`getMyDigestSettings`) | authenticated | — | `200 {frequency}` (`WEEKLY` when no row) | `401` |
| PUT | `/api/v1/me/digest-settings` (`setMyDigestFrequency`) | authenticated | `{frequency: DAILY\|WEEKLY}` | `200 {frequency}` | `400 VALIDATION_FAILED`, `401` |

## 3. Rules and acceptance criteria

- [x] Daily and weekly summary emails of watched threads and new posts, only when there is something new; respects preferences and the mail cap
- [x] Candidates for the weekly run are the live, verified Members without a `DAILY` row (every Member is a candidate for new posts, plan decision 10), read in pages through a new `identity.facade.MemberContacts.verifiedMembers(afterId, limit)` (id and address, same exclusions as `emailsOf`); the daily run reads the `DAILY` rows of `digest_settings`. The plan's slices name notification only; this read is the one addition (derived)
- [x] Job `notification.digests`: a daily run at 07:00 UTC and a weekly run on Monday 07:00 UTC (crons `platform.notification.digests-daily-cron`, `-weekly-cron`, disabled in tests), `@SchedulerLock(name = "notification.digests")`, batches of 200 Members, each Member in its own short transaction (derived)
- [x] Period from the injected `Clock`: daily = the 24 hours before the run, weekly = the 7 days before it; `digest_runs` (`user_id`, `period`, `period_start` = the run's UTC date) is inserted `ON CONFLICT DO NOTHING` in the same transaction as the delivery, so a rerun or a second instance sends nothing twice (derived)
- [x] Content of one digest: the Member's unread `notifications` rows of the period whose type is currently on the `DIGEST` channel (hand-over below), plus the posts published in the period read through `content.facade.PostDirectory.findPublishedBetween(from, to, limit)` (CMS-02; one call per run, not per Member: newest 10 and the count for "and N more") when `NEW_POST` is `DIGEST` or defaulted; a Member with neither gets no email and no `digest_runs` row (derived)
- [x] Respects preferences: a type on `OFF`, `IN_APP` or `EMAIL` never appears; `NEW_POST` `OFF` excludes posts; a Member whose address is missing (not verified, banned) is skipped (derived)
- [x] The delivery has priority `DIGEST` (after `ACCOUNT` and `NOTIFICATION`), template `NOTIFY_DIGEST` (variables `displayName`, `periodLabel`, `items` list of `title` and `link`, `unsubscribeUrl`, `unsubscribeToken`), so the daily cap and its ordering of NTF-02 apply; the job never sends itself (derived)
- [x] Digest unsubscribe scope `DIGEST` (NTF-04): the link in a digest turns every `DIGEST` type to `OFF` (derived)
- [x] `TemplateCheck` is extended for one construct: `th:each="item : ${items}"` over a variable the template declares as a list, with `${item.title}` and `${item.link}` only; the rest of NTF-03's allowlist is unchanged; unit tests for the extension and for attacks through it (NTF-08 reuses the same check) (derived)
- [x] (hand-over from NTF-04) a row whose channel is `DIGEST` is a normal `notifications` row; a test sets `REPLY_IN_WATCHED` to `DIGEST`, calls `notify`, runs the job, and finds one digest holding it
- [x] (hand-over from FRM-10) `forum.reply.created` with `recipientIds` → `REPLY_IN_WATCHED` rows → one digest per watcher with the thread title and link; the second run sends nothing
- [x] `notification.account-deletion` also deletes `digest_settings` and `digest_runs`; the exporter adds the frequency (plan decision 33) (derived)

## 4. Data and events

Migration `V202612120700__notification_digests.sql` (DATABASE §8): `digest_settings` (`user_id` primary key, `frequency VARCHAR(8)` with
`digest_settings_frequency_chk`, `created_at`, `updated_at`); `digest_runs` (`user_id`, `period VARCHAR(8)`, `period_start DATE`, `created_at`; primary key
`digest_runs_pk` on the first three). Java seed `V202612120701__SeedDigestTemplate` (`NOTIFY_DIGEST`, plan decision 30). Reads `content.facade.PostDirectory`,
`identity.facade.MemberContacts` and `MemberDirectory` (names). Events: none published or subscribed (deletion subscriber is NTF-01's). ARCHITECTURE §11 row exists.

## 5. Security

Own rows only (`user_id = sub`). Recipients and addresses come from identity's facades, never from an event. Only published posts reach a digest
(`PostDirectory` filters; a test with a draft and a scheduled post). Template values are escaped; a thread title containing HTML is shown as text.
Unsubscribe uses the NTF-04 token. No audit entry; no email address or digest content in logs.

## 6. Frontend

The digest frequency radio ("Daily" / "Weekly") on `/account/preferences` (`features/notifications/components/DigestFrequency.tsx`, account group),
saved on change, with a note that digests go only to types set to "Digest". Component test.

## 7. Result

Slices A (notification), B (identity) and C (frontend) done.

- A notification: migration `V202612120700__notification_digests.sql` (`digest_settings`, `digest_runs`), Java seed
  `V202612120701__SeedDigestTemplate` (`NOTIFY_DIGEST`, appended to `SeedTemplates.CODES`). `TemplateCheck` allows
  `th:each="item : ${items}"` in HTML and `[# th:each="item : ${items}"]…[/]` in the text body, only in a template that
  declares `items`, with `${item.title}` and `${item.link}` only; `TemplateRendering` turns `items` into a list of
  title and link. Package `notification.digest`: domain `DigestFrequency`, `DigestPeriod`, `DigestItem`, `DigestItems`
  (20 notifications, then a "More unread notifications" line; 10 posts, then "And N more new posts"; absolute links);
  application `Digests` (one run: batches of 200, one transaction per Member, `digest_runs` then the delivery),
  `MyDigestSettings`, `DigestErasure`, `DigestExport`, `DigestStore`; infrastructure `JdbcDigestStore`, `DigestJob`
  (`notification.digests`); api `MyDigestSettingsController`. `NotificationStore.unreadBetween` and
  `ChannelDecision.channelsOfMember` added; account deletion and the data export cover the digest rows.
- B identity: `MemberContacts.verifiedMembers(afterId, limit)` (same exclusions as `emailsOf`). Content gained
  `PostDirectory.findPublishedBetween(from, to, limit)`, which CMS-02 did not have.
- API (operation ids): `getMyDigestSettings`, `setMyDigestFrequency` (`/api/v1/me/digest-settings`, `no-store`).
- C frontend: `DigestFrequency` (Daily / Weekly radio, saved on change) on `/account/preferences`.
- Tests: `DigestItemsTest`, `DigestPeriodTest`, `TemplateCheckTest` (the loop, attacks through it, the seed),
  `TemplateRenderingTest` (the digest in both bodies, a non-list, a missing field), `SampleValuesTest`,
  `MemberContactsIT` (paging, the limit), `PostWorkflowIT` (`findPublishedBetween`), `DigestIT` (the endpoint cases,
  daily and weekly runs, a rerun sends nothing, preferences, the address check, both hand-overs, erasure, export);
  frontend `DigestFrequency.test.tsx`.
- Checks: `-Dmodule=notification`, `-Dmodule=identity`, `-Dmodule=content`, `spotless:check`, `gen-api.sh`; frontend
  `format:check`, `lint`, `typecheck`, `test` (636), `build` with the bundle check green.
- Deviations:
  - Variables: no `unsubscribeToken`; the sender adds `unsubscribeUrl` at send time (plan decision 41).
  - The loop name is fixed to `items` (the one list the check allows).
  - A "More unread notifications" line after 20 notifications; posts read "New post: <title>".
  - An unknown frequency value answers `400 MALFORMED_REQUEST` (the JSON cannot be read), as other enum fields do; a
    missing one answers `400 VALIDATION_FAILED`.
  - The text body escapes `<`, `>` and `&` in titles, as every other text template does with `[[…]]`.
  - The template editor's `SampleValues` gives `items` two sample entries, so NTF-08's preview renders the digest.
