# 0023. The newsletter moves into the platform; subscribers are imported from a Kit export

- Status: Accepted
- Date: 2026-12-06
- Feature: NTF-06, NTF-07, MIG-04

## Context

The brief says the blog's email capture uses Resend. In fact `edgefromzero.dev` captures subscribers with **Kit**
(ConvertKit, API v4, double opt-in) through a Cloudflare Pages Function protected by Turnstile; Resend is not used yet. The
platform sends its own email through Resend SMTP (ADR 0011) and needs its own subscriber list.

## Decision

1. The platform keeps subscribers in `notification.newsletter_subscribers` (email, status `PENDING`/`CONFIRMED`/
   `UNSUBSCRIBED`, source, confirmed at), with double opt-in for new sign-ups (a confirmation link, 7 days) and a one-click
   unsubscribe link in every issue.
2. The import (MIG-04) reads Kit's subscriber CSV export (uploaded by an Administrator): confirmed (active) Kit subscribers
   become `CONFIRMED` with `source = kit`; unsubscribed, bounced and cancelled ones are imported as `UNSUBSCRIBED`, so they
   are never mailed. No Kit API key is needed.
3. Issues are composed in the admin area and sent through the shared daily mail cap (ADR 0011).
4. After the cut-over, the Kit form is gone with the static site; the owner closes the Kit account when the platform has
   sent its first issue (WAITING_ON_USER).

## Consequences

- One list, one sender, no second email provider.
- The list's size decides whether Resend's free tier is enough: 100 emails a day means a 1 000-subscriber issue takes ten
  days (WAITING_ON_USER asks for the count).
