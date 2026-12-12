# MIG-06 — DNS cut-over

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | deploy (+ docs) |
| Status | Planned |
| Depends on | MIG-01, MIG-02, MIG-03, MIG-04, MIG-05 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 4, MIG-06 |

Slices: D deploy and docs (one slice). Migration prefix `V2026121406` (no migration). Decision 23 of the
[phase plan](README.md); [ADR 0021](../../adr/0021-the-static-blog-stays-live-until-the-cut-over.md).

## 1. Goal

The owner moves `edgefromzero.com` from Cloudflare Pages to the VPS in about an hour by following one checklist, checks
the result with one script, and can roll back in five minutes.

## 2. API

No endpoint. Configuration and scripts:

| What | Where |
|---|---|
| Redirect hosts | `REDIRECT_HOSTS` (Caddy environment, default `redirect.invalid`): a second site block answering `301 https://{$DOMAIN}{uri}` |
| After-switch check | `scripts/check-cutover.sh <apex-base> <old-base> [--insecure]` |
| Checklist | DEPLOYMENT.md §10 |

## 3. Rules and acceptance criteria

- [ ] DEPLOYMENT.md §10 complete: checklist, the owner's DNS steps, the checks after the switch (compare-urls against the apex, RSS, OG previews), rollback in 5 minutes by re-attaching the domain to Pages, beta → 301; the static site untouched for 30 days (ADR 0021)
- [ ] Caddy (decision 23): a site block for `{$REDIRECT_HOSTS:redirect.invalid}` with the same Origin CA `tls` files, answering every request with `301 https://{$DOMAIN}{uri}`, marked `# MIG-06`; `REDIRECT_HOSTS` passed to the `caddy` service in `compose.prod.yml` (and the local `app` profile), listed in `deploy/prod/.env.example` with a comment, in LOCAL_DEVELOPMENT.md and DEPLOYMENT.md; `check-env-example.sh` green; `caddy validate` green with the default and with two hosts (derived)
- [ ] DEPLOYMENT §10 rewritten as a checklist with boxes: **step 0 preconditions** (MIG-01 – MIG-05 done; W17 import run on beta; W18's `compare-urls.sh https://edgefromzero.com https://beta.edgefromzero.com` green and attached; Kit import done (L1); `check-launch.sh https://beta.edgefromzero.com` green, the privacy page included (W15); the latest backup and restore test passed; the Origin CA certificate covers `edgefromzero.com` and `*.edgefromzero.com`; OAuth apex callbacks added (L3); a cut-over notice drafted for the newsletter); **the switch** (`.env`: `DOMAIN=edgefromzero.com`, `APP_PUBLIC_URL=https://edgefromzero.com`, `SITE_BETA=false`, `REDIRECT_HOSTS="www.edgefromzero.com beta.edgefromzero.com"`, `sh deploy.sh <tag>`; remove the custom domains from the Pages project, keep the project; DNS `A`/`AAAA @`, `CNAME www`, proxied; purge the cache); **checks within 15 minutes**; **rollback** (5 minutes); **after 30 days** (HSTS, L5; archive Pages; close Kit after the first issue, L4) (derived)
- [ ] `scripts/check-cutover.sh` runs `compare-urls.sh <old-base> <apex-base>` (the old base is the Pages project's `*.pages.dev` address after the switch), checks `/rss.xml` is RSS 2.0 with items whose links start with the apex, three post pages carry `og:title`, `og:image` and an apex canonical, `https://www.<apex>/x` and `https://beta.<apex>/x` answer `301` to `https://<apex>/x`, `robots.txt` allows and names the sitemap, no `X-Robots-Tag`, then `check-launch.sh <apex-base> --expect-indexing`; prints one line per check, exits non-zero on any failure (derived)
- [ ] Rehearsed locally (LOCAL_DEVELOPMENT.md "Cut-over rehearsal"): `DOMAIN=localhost`, `REDIRECT_HOSTS="www.localhost beta.localhost"`, `SITE_BETA=false` on the local production compose; `curl --resolve` shows the `301`s; `check-cutover.sh https://localhost <fixture old base> --insecure` green; the run is part of the close's end-to-end check (derived)
- [ ] The notes the owner needs: members sign in again after the switch (the refresh cookie belongs to the beta host); old comments stay on GitHub (ADR 0020); posts written here during the 30 days are not on the static site, so a rollback hides them until the platform is back (ADR 0021); WAITING_ON_USER L2 points to the checklist and L3 to step 0 (derived)

## 4. Data and events

None. Files: `deploy/prod/Caddyfile`, `deploy/prod/compose.prod.yml`, `deploy/compose.yml`, `deploy/prod/.env.example`,
`scripts/check-cutover.sh`, `docs/DEPLOYMENT.md` §10, `docs/LOCAL_DEVELOPMENT.md`, `docs/ARCHITECTURE.md` §10
(Environments), `docs/WAITING_ON_USER.md` (L2, L3 wording).

## 5. Security

The redirect block answers only `301` to the configured apex (no open redirect: the target host is fixed). HSTS on the
apex stays the Caddy header; Cloudflare's HSTS waits 30 days (L5) so a rollback stays possible. No secret in the
repository; the `.env` values are the owner's.

## 6. Frontend

—

## 7. Result

Filled when built. The real switch is the owner's (L2).
