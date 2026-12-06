# 0016. One VPS with Docker Compose behind Cloudflare (Full strict, Origin CA, 443 open to Cloudflare only)

- Status: Accepted
- Date: 2026-12-06
- Feature: OPS-07, OPS-08

## Context

The owner's budget is about 5 USD a month. The domain `edgefromzero.com` is already a Cloudflare zone (free plan) that
serves the static blog from Cloudflare Pages.

## Decision

1. **One VPS**, 2 vCPU / 4 GB / 40 GB (Hetzner CX22 class), Ubuntu LTS, Docker Engine with the Compose plugin. A `deploy`
   user without a password; SSH by key only, root login off, unattended security upgrades on.
2. **Compose** (`deploy/prod/compose.prod.yml`): `caddy` (80, 443), `app`, `postgres` 16 (not published on the host), a
   `backup` service run by a host timer (ADR 0018). Named volumes `pgdata`, `uploads`, `caddy-data`, `web` (the SPA files),
   `keys` (JWT signing keys). Memory limits: app 1.5 GB, postgres 1 GB.
3. **Cloudflare:** proxied A/AAAA records for `beta` (Phase 1) and the apex and `www` (Phase 4); SSL/TLS mode **Full
   (strict)**; a Cloudflare **Origin CA** certificate (15 years) for `edgefromzero.com` and `*.edgefromzero.com`, mounted
   into Caddy, so Caddy never needs a public ACME certificate; "Always use HTTPS" on.
4. **Firewall:** the host firewall (ufw) allows 443 (and 80) only from Cloudflare's published IP ranges
   (`deploy/prod/cloudflare-ips.sh` refreshes them weekly from `https://www.cloudflare.com/ips-v4` and `-v6`), 22 from
   anywhere with key-only authentication; the provider's cloud firewall mirrors it. Docker's port publishing is bound so
   it cannot bypass ufw (Caddy is the only published container).
5. The client IP is taken from `CF-Connecting-IP`, trusted because only Cloudflare reaches 443.

## Consequences

- About 5 USD a month for the whole platform; one machine to patch.
- No high availability: a VPS failure means restoring from R2 on a new VPS (DEPLOYMENT.md, about 2 hours).
- Everything outside Cloudflare's proxy (direct IP access) is refused, so the origin is hidden and DDoS-shielded by the
  free plan.
