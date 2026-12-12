# MIG-06 — DNS cut-over

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | deploy (+ docs) |
| Status | Done |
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

- [x] DEPLOYMENT.md §10 complete: checklist, the owner's DNS steps, the checks after the switch (compare-urls against the apex, RSS, OG previews), rollback in 5 minutes by re-attaching the domain to Pages, beta → 301; the static site untouched for 30 days (ADR 0021)
- [x] Caddy (decision 23): a site block for `{$REDIRECT_HOSTS:redirect.invalid}` with the same Origin CA `tls` files, answering every request with `301 https://{$DOMAIN}{uri}`, marked `# MIG-06`; `REDIRECT_HOSTS` passed to the `caddy` service in `compose.prod.yml` (and the local `app` profile), listed in `deploy/prod/.env.example` with a comment, in LOCAL_DEVELOPMENT.md and DEPLOYMENT.md; `check-env-example.sh` green; `caddy validate` green with the default and with two hosts (derived)
- [x] DEPLOYMENT §10 rewritten as a checklist with boxes: **step 0 preconditions** (MIG-01 – MIG-05 done; W17 import run on beta; W18's `compare-urls.sh https://edgefromzero.com https://beta.edgefromzero.com` green and attached; Kit import done (L1); `check-launch.sh https://beta.edgefromzero.com` green, the privacy page included (W15); the latest backup and restore test passed; the Origin CA certificate covers `edgefromzero.com` and `*.edgefromzero.com`; OAuth apex callbacks added (L3); a cut-over notice drafted for the newsletter); **the switch** (`.env`: `DOMAIN=edgefromzero.com`, `APP_PUBLIC_URL=https://edgefromzero.com`, `SITE_BETA=false`, `REDIRECT_HOSTS="www.edgefromzero.com beta.edgefromzero.com"`, `sh deploy.sh <tag>`; remove the custom domains from the Pages project, keep the project; DNS `A`/`AAAA @`, `CNAME www`, proxied; purge the cache); **checks within 15 minutes**; **rollback** (5 minutes); **after 30 days** (HSTS, L5; archive Pages; close Kit after the first issue, L4) (derived)
- [x] `scripts/check-cutover.sh` runs `compare-urls.sh <old-base> <apex-base>` (the old base is the Pages project's `*.pages.dev` address after the switch), checks `/rss.xml` is RSS 2.0 with items whose links start with the apex, three post pages carry `og:title`, `og:image` and an apex canonical, `https://www.<apex>/x` and `https://beta.<apex>/x` answer `301` to `https://<apex>/x`, `robots.txt` allows and names the sitemap, no `X-Robots-Tag`, then `check-launch.sh <apex-base> --expect-indexing`; prints one line per check, exits non-zero on any failure (derived)
- [x] Rehearsed locally (LOCAL_DEVELOPMENT.md "Cut-over rehearsal"): `DOMAIN=localhost`, `REDIRECT_HOSTS="www.localhost beta.localhost"`, `SITE_BETA=false` on the local production compose; `curl --resolve` shows the `301`s; `check-cutover.sh https://localhost <fixture old base> --insecure` green; the run is part of the close's end-to-end check (derived)
- [x] The notes the owner needs: members sign in again after the switch (the refresh cookie belongs to the beta host); old comments stay on GitHub (ADR 0020); posts written here during the 30 days are not on the static site, so a rollback hides them until the platform is back (ADR 0021); WAITING_ON_USER L2 points to the checklist and L3 to step 0 (derived)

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

Built in one worktree run (slice D). The real switch is the owner's (WAITING_ON_USER L2, with L3 in its step 0).

- **Caddyfile** (block marked `# MIG-06`, after the site block): `{$REDIRECT_HOSTS:redirect.invalid}` with the same
  Origin CA `tls` files, the `security_headers` snippet (HSTS, no `Server`) and `redir https://{$DOMAIN}{uri} 301`. Caddy
  splits the value at spaces into one site address per host (checked with `caddy adapt`: one route matching both hosts,
  `Location: https://edgefromzero.com{http.request.uri}`). The target host comes from the configuration only: no open
  redirect.
- **Compose and variables.** `compose.prod.yml` passes `REDIRECT_HOSTS: ${REDIRECT_HOSTS:-redirect.invalid}` to `caddy`;
  `deploy/compose.yml` (profile `app`) passes the fixed `redirect.invalid`; the Launch stack inherits the production
  value, so `REDIRECT_HOSTS=… sh deploy/e2e/stack.sh up` rehearses the switch. `deploy/prod/.env.example` lists it with a
  comment (and `APP_PUBLIC_URL`'s comment names the apex value).
- **`scripts/check-cutover.sh <apex-base> <old-base> [--insecure]`** (POSIX sh and curl, like `check-launch.sh`): the URL
  comparison (`compare-urls.sh <old> <apex>` with `--expected-redirects deploy/prod/old-site-redirects.caddy`, the report
  kept in `$TMPDIR` and its path printed), `/rss.xml` RSS 2.0 with items all linking to the apex, the first three posts of
  the feed (`og:title`, `og:image`, an apex canonical, no `X-Robots-Tag`), `www.` and `beta.` + the apex answering `301`
  to `https://<apex host>/x?check=cutover`, `robots.txt` allowing and naming `<apex>/sitemap.xml`, no `X-Robots-Tag` on
  `/`, then `check-launch.sh <apex> --expect-indexing`. One `ok`/`FAIL` line per check, every check runs, exit `0`/`1`,
  `2` on a usage error. Tests: `scripts/check-cutover/test/` (`node --test`, 5 tests: a complete switch over HTTPS with
  `--insecure`; each broken piece named with the others still passing; the site still in beta; a feed that is not RSS
  and an unreachable old site; usage errors) against `fixture-platform.mjs`, a stand-in that reuses compare-urls' fixture
  sites and plays Caddy's headers and redirect hosts. CI: a `deploy-files` step (`sh -n` and the tests).
- **Docs.** DEPLOYMENT.md §10 rewritten as the checklist (step 0, the switch, the checks, rollback, after 30 days, what
  changes for members and readers); §7 step 2 names `REDIRECT_HOSTS`. LOCAL_DEVELOPMENT.md "Cut-over rehearsal".
  ARCHITECTURE §10 Environments. WAITING_ON_USER L2 (the checklist and the check) and L3 (step 0; the GitHub OAuth app's
  single callback). GLOSSARY: Redirect host, Cut-over check.

Checks run here: `caddy validate` in `caddy:2.8.4-alpine` with a throwaway self-signed pair at `/certs/origin.*`: green
with the default, with two hosts (`www.edgefromzero.com beta.edgefromzero.com`, `DOMAIN=edgefromzero.com`) and with the
rehearsal hosts; an empty value and a host equal to `DOMAIN` fail (hence the compose default and the runbook's warning);
`caddy fmt` no diff. `check-env-example.sh` green (35 variables); `config -q` of `deploy/compose.yml --profile app`, of
`compose.prod.yml` with `.env.example` and of the Launch stack. `node --test scripts/check-cutover/test/*.test.mjs` 5/5;
`node --test 'scripts/compare-urls/**/*.test.mjs'` 47/47 (unchanged). Rehearsal at the Caddy level: the real Caddyfile in
`caddy:2.8.4-alpine` with `DOMAIN=localhost`, `SITE_BETA=false`, `REDIRECT_HOSTS="www.localhost beta.localhost"` on
ports 443 and 80, the stand-in platform as `app:8080`, the fixture old site on the host: `curl --resolve` on both hosts
answered `301 https://localhost/posts/a/?page=2` (port 80: Caddy's `308` to HTTPS first); `check-cutover.sh
https://localhost <fixture old base> --insecure` green (10 URLs, 3 posts, both hosts, robots, the launch check). The same
Caddy with `SITE_BETA=true` and the default host: the redirect hosts refuse the TLS handshake, `X-Robots-Tag` is back
and the check fails with 7 lines. Containers removed.

Deviations:

- The rehearsal with the real app image (posts imported, the platform's feed and head tags) is left to the phase close's
  end-to-end step 9, as the criterion says; this machine cannot build the plain image and the local one predates
  MIG-03's head tags. Here Caddy is real and the app is the stand-in.
- The redirect check expects `https://<apex host>/x` without a port (Caddy's target names none), and fetches the redirect
  hosts with the apex base's scheme and port, so the tests run on plain HTTP and random ports.
- The check takes up to three posts from the feed and fails only when none links to the apex (a feed with one or two
  posts still checks those).
- `deploy/compose.yml` gets the fixed `redirect.invalid` rather than a variable: the rehearsal runs on the Launch stack
  (port 443), since the redirect target names no port and the profile listens on 8443.
- The runbook keeps a copy `.env.beta` on the VPS for the rollback and takes a fresh backup as the switch's first step;
  a GitHub OAuth app that holds one callback URL is swapped during the switch and back on a rollback (L3).

Suggestion (not done): a CI step that runs `caddy validate` of the Caddyfile with the default and two redirect hosts
(Docker is on GitHub's runners; the step needs a throwaway pair).

Phase close (2026-12-12): the rehearsal with the real app (an image of the current code, the fixture posts imported):
`SITE_BETA=false REDIRECT_HOSTS="www.localhost beta.localhost" sh deploy/e2e/stack.sh up`; both hosts answered `301
https://localhost/<same path and query>`, `/` had no `X-Robots-Tag`, `robots.txt` allowed and named the sitemap;
`check-cutover.sh https://localhost <fixture old site> --insecure` → `Cut-over check: 0 failed` (14 URLs green, the feed
on the apex, three posts' share tags, both redirect hosts, robots, the launch check with `--expect-indexing`). Two
stand-ins of that throwaway stack, outside the repository, made it green: an `og-default.png` in the web volume (the
Old site's asset is W17) and a privacy text written into `content.site_pages` (W15).
