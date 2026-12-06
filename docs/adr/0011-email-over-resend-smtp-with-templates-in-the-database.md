# 0011. Email over SMTP (Resend in production, Mailpit locally), Thymeleaf templates stored in the database

- Status: Accepted
- Date: 2026-12-06
- Feature: NTF-02, NTF-03

## Context

The platform sends account emails (verification, reset, export ready), notifications, digests and the newsletter. The owner
chose Resend's free tier (3 000 emails a month, 100 a day). EduMng's notification service settled templates and delivery in
its ADR 0030.

## Decision

1. `spring-boot-starter-mail` behind an `EmailSender` port; SMTP settings `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`,
   `MAIL_PASSWORD`, `MAIL_FROM`; production `smtp.resend.com:465` (user `resend`, password = the API key), locally
   Mailpit. No provider SDK.
2. Templates in `notification.email_templates` (code, subject, HTML body, text body), seeded by Flyway and editable by an
   Administrator (NTF-08); rendered by the Thymeleaf engine alone over a string resolver, with an allowlist check of the
   expressions (only the template's listed variables, escaped). English only.
3. Ordinary emails are `PENDING` rows of `notification.email_deliveries`, sent by a job outside any transaction, retried
   after 1, 5 and 30 minutes, then `FAILED`. Emails with a single-use link are rendered and sent by the subscriber itself
   and only their outcome is stored (the link never is).
4. A daily cap (`MAIL_DAILY_LIMIT`, default 90, under Resend's 100) is shared by all mail: account emails first, then
   notifications, digests and the newsletter, which continue the next day.
5. Every bulk email carries `List-Unsubscribe` and `List-Unsubscribe-Post` headers and a one-click unsubscribe link.

## Consequences

- A provider change is configuration. Resend needs the sending domain verified with DNS records in Cloudflare
  (WAITING_ON_USER).
- At 100 emails a day, a newsletter to a large list takes several days; past that, a paid plan (about 20 USD a month) is the
  owner's decision.
