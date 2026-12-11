# NTF-06 — Newsletter subscription

| | |
|---|---|
| Phase | 2 — Community |
| Module | notification (+ frontend) |
| Status | Planned |
| Depends on | P0 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, NTF-06 |

Slices: A notification · C frontend

## 1. Goal

A Guest joins the Newsletter with an address and a double opt-in; a Member subscribes with their verified address in one click;
nobody learns from the answer whether an address is already known.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/public/newsletter/subscriptions` (`requestNewsletterSubscription`) | public | `{email, website?, captchaToken?}` | `202 {}` always | `400 VALIDATION_FAILED` (address format), `400 CAPTCHA_FAILED`, `429 RATE_LIMITED` |
| POST | `/api/v1/public/newsletter/confirmation` (`confirmNewsletterSubscription`) | public | `{token}` | `200 {status: "CONFIRMED"}` | `400 NEWSLETTER_TOKEN_INVALID` (unknown, used or expired) |
| GET | `/api/v1/me/newsletter` (`getMyNewsletterSubscription`) | authenticated | — | `200 {subscribed}` | `401` |
| PUT | `/api/v1/me/newsletter` (`setMyNewsletterSubscription`) | authenticated | `{subscribed}` | `200 {subscribed}` | `401`, `409 NEWSLETTER_EMAIL_UNVERIFIED` |

## 3. Rules and acceptance criteria

- [ ] `/subscribe/` form (also under posts): double opt-in (confirmation link 7 days), honeypot, 3/hour/IP, the same answer for known addresses; members can subscribe from their settings in one click
- [ ] Address lower-cased and trimmed, at most 254 characters; the first request inserts a `PENDING` row and a token (256 random bits, SHA-256 stored, `confirm_expires_at` = now + 7 days) and publishes the sensitive event; a `PENDING` address gets a new token (the earlier one stops working) and a new event; a `CONFIRMED` address gets no event; an `UNSUBSCRIBED` address becomes `PENDING` again with a new token. All four answer `202 {}` (derived)
- [ ] Limit 3 per hour per client IP (ADR 0012), in memory with `RequestRateLimiter` (3 tokens, refilling 3 an hour, injected `Clock`), counted before anything else, also for a filled honeypot; the fourth request → `429` with `Retry-After` (derived)
- [ ] Honeypot `website` filled: `202 {}`, nothing stored, no event (ADR 0012). `CaptchaVerifier.verify(captchaToken, ip)` runs after the limiter; the no-op adapter always passes, a stub returning false gives `400 CAPTCHA_FAILED` (derived)
- [ ] Sensitive event `notification.newsletter.confirmation-requested` (v1) is handled by `notification.newsletter-confirmation-email`, which calls `sendNow` with `NEWSLETTER_CONFIRM` (variables `link`, `expiresInDays`) outside any transaction; the link `APP_PUBLIC_URL/subscribe/confirm#token=<raw>` is never stored (ADR 0026, plan decision 29)
- [ ] Confirm: one conditional `UPDATE … SET status = 'CONFIRMED', confirmed_at = now, confirm_token_hash = NULL WHERE confirm_token_hash = ? AND confirm_expires_at > now AND status = 'PENDING'`; a second use or an expired token → `400 NEWSLETTER_TOKEN_INVALID`; a multi-thread test: two parallel confirms, one `200` (derived)
- [ ] A Member subscribes with the verified address read through `identity.facade.MemberContacts.emailsOf`: the row is `CONFIRMED` at once, `source = member`, `user_id` set; an existing form row with that address is linked and confirmed. Without a verified address → `409 NEWSLETTER_EMAIL_UNVERIFIED`. `subscribed: false` sets `UNSUBSCRIBED` and `unsubscribed_at`; both idempotent (plan decision 29)
- [ ] `notification.account-deletion` deletes the subscriber row linked to the account; the export lists the subscription status (plan decision 33) (derived)
- [ ] The unsubscribe link of an issue is not made here: NTF-07 issues a subscriber-scope token per send (NTF-04's table); the `unsubscribe_token_hash` column of DATABASE §8 stays unused (derived)
- [ ] Gives to CMS-12 and NTF-07: the reusable `SubscribeForm`, and `NewsletterSubscribers.confirmedAfter(id, limit)` (id-ordered pages of confirmed subscribers) (derived)

## 4. Data and events

Migration `V202612111000__notification_newsletter_subscribers.sql`: `newsletter_subscribers` (S, V): `email VARCHAR(254)`, `user_id UUID` NULL,
`status` (`PENDING`/`CONFIRMED`/`UNSUBSCRIBED`, `…_status_chk`), `source` (`form`/`member`/`kit`, `…_source_chk`), `confirmed_at`, `unsubscribed_at`,
`unsubscribe_token_hash CHAR(64)` NULL (unused), plus `confirm_token_hash CHAR(64)` NULL and `confirm_expires_at` NULL (DATABASE §8 lists neither: add them);
`newsletter_subscribers_email_uq` on the lower-cased address, index on `user_id` and `confirm_token_hash`. Java seed `V202612111001__SeedNewsletterConfirmTemplate`
(`NEWSLETTER_CONFIRM`). Publishes `notification.newsletter.confirmation-requested` (sensitive, v1: `subscriberId`, `email`, `link`, `expiresAt`); subscribes to it in the same module (inbox checked, `sendNow` retried by the relay).

## 5. Security

Anonymous endpoint, one answer for every address state; the confirmation link carries the token in the fragment and the SPA POSTs it (ADR 0026); the token and the address are never logged; the event is sensitive (deleted after delivery, no dead-letter envelope).
The newsletter is a list, not an account: no BCrypt equalising, the outbox keeps both paths at one insert. Member routes use `sub` only. No audit entry (a subscriber's own action).

## 6. Frontend

Public group: `/subscribe/` (`SubscribePage`) and `/subscribe/confirm` (`SubscribeConfirmPage`, reads the fragment, POSTs, shows success or "This link has expired" with a link back to the form). `features/newsletter/components/SubscribeForm.tsx`: email, a visually hidden `website` field (`tabindex=-1`, `aria-hidden`, `autocomplete=off`), submit; the answer text is the same for every address ("Check your inbox to confirm"). The account setting `NewsletterSetting` (one checkbox) is mounted on `/account/preferences` (NTF-04's page). Tests: form states, honeypot not visible to a screen reader, confirm page with a valid and an invalid token.

## 7. Result
