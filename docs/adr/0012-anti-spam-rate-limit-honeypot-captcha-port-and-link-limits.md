# 0012. Anti-spam: rate limits, a honeypot, a captcha port, trust levels and link limits for new members

- Status: Accepted
- Date: 2026-12-06
- Feature: FRM-14, IDN-01, NTF-06

## Context

Registration, the newsletter form and the forum are open to the internet. The old blog protects its subscribe form with
Cloudflare Turnstile; a captcha needs keys (a secret) and is an outside service call. EduMng settled the layers in its ADR
0015.

## Decision

1. **Rate limits** (ADR 0006): register 5/hour/IP, newsletter subscribe 3/hour/IP, new threads 3/day and replies 20/day
   for trust level 0, higher limits per level; `429` with `Retry-After`.
2. **Honeypot**: a hidden `website` field on every anonymous form and the composer; a filled one answers success and
   stores nothing.
3. **`CaptchaVerifier` port** in `common`, with a no-op adapter unless `CAPTCHA_PROVIDER` is set. The Turnstile adapter
   is written when the owner approves it and provides the keys (WAITING_ON_USER); the forms then send `captchaToken`.
4. **Trust levels** (identity, recomputed nightly from forum activity): 0 new, 1 basic (read 30 minutes, 5 replies, 2 days
   since registration), 2 member (20 replies, 10 days, no upheld report), 3 regular (set by an Administrator).
   Level 0: at most 2 links per post, no images, no YouTube; level 1: 5 links, images; level 2: no limit, YouTube.
5. **Reports**: 3 reports from members of trust level 2 or more hide a reply until a Moderator decides (FRM-12).
6. Links in member content get `rel="nofollow ugc"` (ADR 0009).

## Consequences

- Works without accounts or network; Turnstile is an adapter and two variables away.
- A shared IP (an office) shares the anonymous limits.
- The thresholds are site settings, tuned without a release.
