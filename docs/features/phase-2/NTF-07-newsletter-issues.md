# NTF-07 — Newsletter issues

| | |
|---|---|
| Phase | 2 — Community |
| Module | notification (+ frontend) |
| Status | Planned |
| Depends on | NTF-06, NTF-04, CMS-02 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, NTF-07 |

Slices: A notification · C frontend

## 1. Goal

An Administrator writes an issue (or builds it from a published post), previews it, sends a test to self and sends it to every
confirmed Subscriber, spread over the daily mail cap, watching the progress.

## 2. API

All `NEWSLETTER_SEND` (staff token, `mfa: true`), under `/api/v1/admin/newsletter/issues`.

| Method | Path | Request | Success | Errors (`code`) |
|---|---|---|---|---|
| POST | `` (`createNewsletterIssue`) | `{subject, bodyHtml}` | `201` issue `DRAFT` | `400 VALIDATION_FAILED`, `403` |
| POST | `/from-post/{postId}` (`createNewsletterIssueFromPost`) | — | `201` issue `DRAFT` | `404 NOT_FOUND`, `409 POST_NOT_PUBLISHED` |
| GET | `` (`listNewsletterIssues`) `?status&page` | — | `200` page, newest first (the archive) | `403` |
| GET | `/{id}` (`getNewsletterIssue`) | — | `200` issue with progress | `403`, `404` |
| PUT | `/{id}` (`updateNewsletterIssue`) | `{subject, bodyHtml, version}` | `200` | `400`, `404`, `409 ISSUE_NOT_EDITABLE`, `409 CONFLICT` (stale version) |
| GET | `/{id}/preview` (`previewNewsletterIssue`) | — | `200 {subject, html, text}` as a Subscriber would get it | `404` |
| POST | `/{id}/test` (`sendNewsletterTest`) | — | `202` | `404`, `409 EMAIL_NOT_AVAILABLE`, `429 RATE_LIMITED` |
| POST | `/{id}/send` (`startNewsletterSend`) | — | `202` issue `SENDING` | `404`, `409 ISSUE_NOT_SENDABLE`, `409 ISSUE_SEND_IN_PROGRESS`, `409 NO_RECIPIENTS` |

## 3. Rules and acceptance criteria

- [ ] Administrator composes an issue (subject, body with the editor, or "from post"), previews, sends a test to self, sends to confirmed subscribers within the daily cap with progress shown; unsubscribe link and headers; issue archive in admin
- [ ] Subject 3–200 characters, plain text; body is sanitized on save with `HtmlSanitizer` policy POST (plan decision 4), at most 200 kB; only a `DRAFT` is editable; `from-post` takes the title as subject and the excerpt plus a "Read the post" link to the post's public URL from `PostDirectory` (published only, `post_id` kept) (derived)
- [ ] Rendering through template `NEWSLETTER_ISSUE` (variables `subject`, `bodyHtml`, `unsubscribeUrl`, `unsubscribeToken`): a narrow addition to `TemplateCheck` allows `th:utext="${bodyHtml}"` for the variable `bodyHtml` only, whose value the application guarantees sanitized; relative `/media/…` image and link addresses become absolute from `APP_PUBLIC_URL`, a `data-youtube-id` placeholder becomes a plain link to the video, no tracking pixel (derived)
- [ ] Test send: one delivery to the Administrator's own verified address (`MemberContacts.emailsOf`, subject prefixed `[Test]`), priority `NEWSLETTER`, without unsubscribe headers (the footer says "Test send"); at most 5 per hour per Administrator, counted from `email_deliveries` of the account (derived)
- [ ] Send: one conditional `UPDATE … SET status = 'SENDING', recipient_count = <confirmed now>, started_at = now WHERE id = ? AND status = 'DRAFT'`; a second call, or another issue while one is `SENDING` → `409`; audit `newsletter.sent` (actor the Administrator, target `newsletter-issue`/id, `after {recipientCount}`) in the same transaction (derived)
- [ ] Job `notification.newsletter-sender` (every minute, `@SchedulerLock`): for the `SENDING` issue it reads the next page of `CONFIRMED` subscribers (`NewsletterSubscribers.confirmedAfter`), and per subscriber, in one short transaction, inserts `newsletter_sends` (unique `issue_id`, `subscriber_id`), a fresh subscriber-scope token in `unsubscribe_tokens` and an `email_deliveries` row (priority `NEWSLETTER`); it queues at most the day's remaining cap (`MAIL_DAILY_LIMIT` less `daily_mail_count.sent` and the `PENDING` newsletter rows), so a large list takes several days and nothing waits in the queue for long; subscribers who left are skipped at queue time (derived)
- [ ] Progress: `GET /{id}` returns `status`, `recipientCount`, `queuedCount` (sends), `sentCount` (sends whose delivery is `SENT`), `failedCount`, `startedAt`, `finishedAt`; the issue becomes `SENT` with `finished_at` when every counted send ended `SENT`, `FAILED` or `DISCARDED`; a Subscriber confirmed after the start does not receive this issue (derived)
- [ ] Idempotent and crash-safe: a rerun of the job after a failure queues each subscriber once (the unique key), and two instances cannot double-queue (ShedLock plus the key); a multi-thread test calls the batch twice at once (derived)
- [ ] Every delivery carries the `List-Unsubscribe` headers and the body link of ADR 0030, built from the token of its own send (NTF-04's sender rule)
- [ ] (hand-over from NTF-06) `confirmedAfter` returns only `CONFIRMED` rows in id order; a `PENDING` or `UNSUBSCRIBED` address never gets an issue; one-click unsubscribe from an issue turns the row `UNSUBSCRIBED` and a following issue skips it
- [ ] (hand-over from NTF-04) the unsubscribe token endpoint handles the subscriber scope; a test follows the header URL of a queued issue delivery and unsubscribes
- [ ] (hand-over from CMS-02) "from post" works only for a post `PUBLISHED` through `PostDirectory`; a draft, scheduled or unpublished post → `409 POST_NOT_PUBLISHED`

## 4. Data and events

Migration `V202612111400__notification_newsletter_issues.sql` (DATABASE §8): `newsletter_issues` (S, V): `subject VARCHAR(200)`, `body_html TEXT`, `post_id UUID` NULL
(no foreign key), `status` (`DRAFT`/`SENDING`/`SENT`, check), `recipient_count`, `sent_count`, `started_at`, `finished_at`; `newsletter_sends`: (`issue_id`, `subscriber_id`) primary key,
`delivery_id`, `created_at`, foreign keys inside the schema, index on `delivery_id`. Java seed `V202612111401__SeedNewsletterIssueTemplate`. Variables of a delivery
hold `bodyHtml` (accepted size: at most the cap per day times the body size, rows deleted 90 days after `SENT`). No new event (the audit entry travels as `notification.audit.recorded`). Job row exists in ARCHITECTURE §11.

## 5. Security

`NEWSLETTER_SEND` on every method, data-level: ids are plain admin resources, `404` for unknown. The only unescaped output is the sanitized `bodyHtml`. Subscribers' addresses are
read inside the module and never leave it; the list is never shown to the browser (progress counts only). Audit `newsletter.sent`. Test sends are rate limited; no address in logs.

## 6. Frontend

Admin group (`features/newsletter/pages`, menu item gated `<Can perm="NEWSLETTER_SEND">`): `/admin/newsletter` (issues and archive, status chips, progress bar), `/admin/newsletter/new`
(subject, `RichTextEditor` from the lazy editor chunk, "start from a post" picker over published posts), `/admin/newsletter/:id` (edit while `DRAFT`, Preview in a sandboxed iframe, "Send a test to me", "Send to
subscribers" with a confirmation dialog stating the recipient count; while `SENDING` it polls every 5 s and shows "n of m sent"). Tests for the dialog and the progress.

## 7. Result
