# NTF-02 — Email delivery

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | notification |
| Status | Planned |
| Depends on | OPS-02, OPS-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, NTF-02 |

## 1. Goal

The notification module sends email through one port: queued emails by a job with retries, emails with a single-use link
at once by the subscriber that received them, all within one shared daily cap.

## 2. API

No HTTP endpoint (the admin view of failed deliveries is ADM-06, Phase 2). Inside notification:

| Type | Use |
|---|---|
| `EmailSender` port (`send(OutgoingEmail)`, `OutgoingEmail` = to, subject, html, text, headers) | `SmtpEmailSender` (Spring Mail), selected always; tests use a recording fake |
| `EmailDeliveryService.enqueue(to, userId, templateCode, variables, priority)` | Writes a `PENDING` row in the caller's transaction |
| `EmailDeliveryService.sendNow(to, userId, templateCode, variables)` | For sensitive emails: renders (NTF-03), sends outside a transaction, records only the outcome |

## 3. Rules and acceptance criteria

- [ ] ADR 0011: `EmailSender` port; `PENDING` → `SENT` / `FAILED` with retries 1, 5, 30 min; sensitive emails sent by the
      subscriber and never stored with their link; the shared daily cap; Mailpit locally; one adapter test against a
      Mailpit container
- [ ] Job `notification.email-sender` every 10 s (`platform.notification.sender-interval`, disabled in tests): takes due
      `PENDING` rows by (`priority`, `next_attempt_at`) in a short transaction (`FOR UPDATE SKIP LOCKED`, marks them
      in progress by moving `next_attempt_at`), sends outside any transaction, records the outcome in another (derived,
      CODING_RULES → outside calls)
- [ ] Failure: attempt 1, 2, 3 failed → next attempt after 1, 5, 30 minutes; the fourth failure → `FAILED` with
      `last_error` (class + SMTP reply code, no address) (derived)
- [ ] Daily cap `MAIL_DAILY_LIMIT` (default 90) counted in `notification.daily_mail_count` with one upsert per send (UTC
      day): `ACCOUNT` priority is always sent and counted; other priorities wait for the next day once the count reaches
      the cap (derived, plan decision 10)
- [ ] `sendNow` (sensitive): renders, sends, then writes a delivery row with `sensitive = true`, `variables = null`, status
      `SENT` or throws on failure (the event relay retries the subscriber, OPS-02); the link is never stored (derived)
- [ ] Every message has `From: MAIL_FROM`, a text and an HTML part; `List-Unsubscribe` is not added to account emails (no
      bulk) (derived)
- [ ] Job `notification.delivery-cleanup` daily: deletes `SENT` rows older than 90 days; added to ARCHITECTURE §11
      (derived, gap 9)
- [ ] Variables `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, `MAIL_DAILY_LIMIT` in
      LOCAL_DEVELOPMENT.md (derived)
- [ ] Tests: unit tests for the retry schedule and the cap rule; integration tests for the job (due rows, `SKIP LOCKED`,
      cap, retries with a failing fake); `SmtpEmailSenderIT` against `axllent/mailpit` (Testcontainers `GenericContainer`,
      reads the message through Mailpit's HTTP API)

## 4. Data and events

Migration `V202612070110__notification_email_deliveries.sql` (DATABASE §8):

- `email_deliveries` (S): `to_address VARCHAR(254)`, `user_id UUID` null (gap 4: the export and the deletion find a
  member's rows), `template_code VARCHAR(64)`, `variables JSONB` null, `sensitive BOOLEAN`, `priority` check
  `ACCOUNT`/`NOTIFICATION`/`DIGEST`/`NEWSLETTER`, `status` check `PENDING`/`SENT`/`FAILED`/`DISCARDED`, `attempts INT`,
  `next_attempt_at`, `last_error`, `sent_at`; `email_deliveries_due_idx` (`status`, `priority`, `next_attempt_at`),
  `email_deliveries_user_idx` (`user_id`).
- `daily_mail_count` (`day DATE` pk, `sent INT`).

DATABASE §8 updated (the `user_id` column). No events published.

## 5. Security

Addresses and variables are personal data: never logged. A sensitive delivery row holds no variables. SMTP credentials
only from the environment (W7).

## 6. Frontend

—

## 7. Result

