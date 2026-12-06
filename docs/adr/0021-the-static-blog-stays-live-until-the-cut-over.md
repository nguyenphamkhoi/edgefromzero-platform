# 0021. The static blog stays live and untouched until the cut-over; it remains the rollback

- Status: Accepted
- Date: 2026-12-06
- Feature: MIG-06

## Context

`edgefromzero.com` serves the static Astro blog from Cloudflare Pages, with its readers, feed subscribers and backlinks.
The platform must not disturb it while it is built, and a failed switch must be reversible in minutes.

## Decision

1. Phases 1–3 run only at `beta.edgefromzero.com`; nothing in this repository writes to `edgefromzero.dev` or to the Pages
   project.
2. Phase 4 imports the content with identical slugs (MIG-01), compares every old URL with the new site automatically
   (MIG-03), and only then the owner switches DNS: the apex and `www` records move from the Pages project to the VPS
   (proxied), DEPLOYMENT.md §10 step by step.
3. The Pages project and its custom domain binding stay configured (the domain detached, not deleted) for 30 days after
   the cut-over: rolling back is re-attaching the domain to Pages, about 5 minutes.
4. After the cut-over, `beta.edgefromzero.com` answers 301 to the apex.
5. New posts written on the platform during those 30 days are not on the static site; a rollback loses them from public
   view (they stay in the database) until the platform is back.

## Consequences

- No reader ever sees a half-built site.
- Posts written in the old repository after the import must be imported again (MIG-01 is re-runnable and skips unchanged
  posts).
