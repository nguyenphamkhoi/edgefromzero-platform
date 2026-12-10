# NTF-02 — Email delivery

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | notification |
| Status | Done |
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

- [x] ADR 0011: `EmailSender` port; `PENDING` → `SENT` / `FAILED` with retries 1, 5, 30 min; sensitive emails sent by the
      subscriber and never stored with their link; the shared daily cap; Mailpit locally; one adapter test against a
      Mailpit container
- [x] Job `notification.email-sender` every 10 s (`platform.notification.sender-interval`, disabled in tests): takes due
      `PENDING` rows by (`priority`, `next_attempt_at`) in a short transaction (`FOR UPDATE SKIP LOCKED`, marks them
      in progress by moving `next_attempt_at`), sends outside any transaction, records the outcome in another (derived,
      CODING_RULES → outside calls)
- [x] Failure: attempt 1, 2, 3 failed → next attempt after 1, 5, 30 minutes; the fourth failure → `FAILED` with
      `last_error` (class + SMTP reply code, no address) (derived)
- [x] Daily cap `MAIL_DAILY_LIMIT` (default 90) counted in `notification.daily_mail_count` with one upsert per send (UTC
      day): `ACCOUNT` priority is always sent and counted; other priorities wait for the next day once the count reaches
      the cap (derived, plan decision 10)
- [x] `sendNow` (sensitive): renders, sends, then writes a delivery row with `sensitive = true`, `variables = null`, status
      `SENT` or throws on failure (the event relay retries the subscriber, OPS-02); the link is never stored (derived)
- [x] Every message has `From: MAIL_FROM`, a text and an HTML part; `List-Unsubscribe` is not added to account emails (no
      bulk) (derived)
- [x] Job `notification.delivery-cleanup` daily: deletes `SENT` rows older than 90 days; added to ARCHITECTURE §11
      (derived, gap 9)
- [x] Variables `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, `MAIL_DAILY_LIMIT` in
      LOCAL_DEVELOPMENT.md (derived)
- [x] Tests: unit tests for the retry schedule and the cap rule; integration tests for the job (due rows, `SKIP LOCKED`,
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

Built in `com.edgefromzero.notification.email`:

- `domain`: `EmailPriority`, `RetrySchedule` (1, 5, 30 min, then final), `DailyCap`.
- `application`: ports `EmailSender` (+ `EmailSendException`, `OutgoingEmail`) and `EmailRenderer`; `EmailDeliveryService`
  (`enqueue` needs the caller's transaction, `sendNow` sends first and stores a `SENT` row with `sensitive = true` and no
  variables); `EmailSenderRound` (claim `FOR UPDATE SKIP LOCKED` with a 5-minute lease, send outside any transaction,
  record the outcome in another); `DeliveryCleanup`; `EmailDeliveries` (SQL).
- `infrastructure`: `SmtpEmailSender` (Spring Mail, `From` from `MAIL_FROM`, text + HTML, error = class + SMTP reply
  code), jobs `notification.email-sender` (`platform.notification.sender-interval`, 0 = off) and
  `notification.delivery-cleanup` (`platform.notification.delivery-cleanup-cron`, `-` = off), `UnavailableEmailRenderer`.
- Migration `V202612070110__notification_email_deliveries.sql`; `spring-boot-starter-mail` added (ARCHITECTURE §2 lists mail).
- Cap: account rows are claimed first and each uses a slot; the other priorities are claimed only while slots are left, so
  they stay `PENDING` until the next UTC day.

Deviations and notes:

- `EmailRenderer` is a port added here because `sendNow` and the job must render and NTF-03 does not exist yet;
  `UnavailableEmailRenderer` throws until NTF-03 supplies the Thymeleaf renderer (delete the stand-in then). Nothing enqueues
  an email before NTF-03.
- Keys kept as OPS-04 named them: `platform.mail.daily-limit` (default 90, local profile 1000), plus `platform.mail.from`.
  Extra variables `MAIL_AUTH`, `MAIL_SSL` (Resend needs login and TLS on port 465), `MAIL_USERNAME`, `MAIL_PASSWORD`.
- `deploy/prod/.env.example` does not exist yet (OPS-07/OPS-08): those variables must be added there when it is created.
  The Resend account is already W7 in WAITING_ON_USER.
- `PostgresTestBase.DockerCondition` made public so `SmtpEmailSenderIT` (Mailpit container `axllent/mailpit:v1.21`) skips
  without Docker like the other integration tests.

Checks: `./mvnw clean verify -Dmodule=notification` green (unit tests and architecture tests run); `EmailDeliveryIT` (11
tests) and `SmtpEmailSenderIT` written but skipped, no Docker. On the work machine:
`(cd backend && ./mvnw clean verify -Dmodule=notification -Dit.requireDocker=true)`.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
