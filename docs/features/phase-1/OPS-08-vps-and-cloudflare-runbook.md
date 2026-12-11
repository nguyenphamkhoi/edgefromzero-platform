# OPS-08 — VPS and Cloudflare runbook

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | deploy (+ `docs/DEPLOYMENT.md`) |
| Status | Done |
| Depends on | OPS-07 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-08 |

## 1. Goal

The owner can take a rented VPS and the Cloudflare zone to a running beta by following one runbook whose every step
matches the files in `deploy/prod/`; a deploy is one script that pulls a tag, starts it and rolls back when it does not
come up.

## 2. API

—

## 3. Rules and acceptance criteria

- [x] `docs/DEPLOYMENT.md` steps 1–8 complete and checked against the files; `deploy/prod/cloudflare-ips.sh` (ufw rules
      for Cloudflare ranges), `deploy/prod/deploy.sh <tag>` (pull, copy SPA files, up, wait for `/readyz`, roll back on
      failure), `deploy/prod/.env.example` with every variable and no value; the owner's steps listed in WAITING_ON_USER
- [x] `deploy.sh` (POSIX `sh`, `set -eu`): the tag from `$1` or, under the forced SSH command, from
      `SSH_ORIGINAL_COMMAND`; only `main` or `sha-[0-9a-f]{7,40}` accepted, anything else exits 2 before any action
      (DEPLOYMENT §8); works in `PLATFORM_DIR` (default `/opt/platform`); one run at a time (`flock` on
      `PLATFORM_DIR/.deploy.lock`, or a lock directory when `flock` is missing) (derived)
- [x] `deploy.sh` steps: `docker pull`; refresh `compose.prod.yml`, `Caddyfile`, `cloudflare-ips.sh` (and `backup/` once
      OPS-11 exists) from the image's `deploy-files` (OPS-07); a changed `deploy.sh` is written as `deploy.sh.new` and
      reported, never replaced while it runs; the SPA copied into the `web` volume with the image's `copy-web`;
      `IMAGE_TAG=<tag>` written into `.env`; `docker compose -f compose.prod.yml up -d --remove-orphans`; `/readyz`
      polled through `docker compose exec -T app curl -fsS localhost:8080/readyz` for up to 180 s (derived)
- [x] Roll back on failure (pull, start or readiness): the same steps with the tag in `PLATFORM_DIR/current-tag` (SPA
      included), then exit 1 with "rolled back to <tag>"; success writes `current-tag` and `previous-tag`. Migrations
      are additive (CODING_RULES → expand–contract), so the older image runs on the newer schema (derived)
- [x] `deploy.sh --dry-run <tag>` prints every command instead of running it (runs without Docker) (derived)
- [x] `cloudflare-ips.sh` (run as root): downloads `https://www.cloudflare.com/ips-v4` and `-v6`; refuses an empty list
      or a line that is not a CIDR (the old rules stay); replaces the ufw rules commented `cloudflare` for TCP 443 and
      80 and mirrors them in the `DOCKER-USER` chain (Docker's published ports bypass ufw, DEPLOYMENT §5); `--dry-run`
      prints the rules; `deploy/prod/systemd/cloudflare-ips.service` and `.timer` (weekly) (derived, ADR 0016)
- [x] `.env.example`: every variable of `compose.prod.yml` (OPS-11 adds those of the backup service), grouped with a
      comment each (meaning, how to generate it, the value to use where it is fixed, such as `TRUSTED_PROXY_HEADER` =
      `CF-Connecting-IP`), every value empty; `deploy/prod/test/check-env-example.sh` fails when a `${VAR}` of a compose
      file is missing from it or it lists a variable no file uses (derived)
- [x] DEPLOYMENT.md brought in line with the files: §1 tree (`current-tag`, `systemd/`), §4 the timer install
      (`systemctl enable --now cloudflare-ips.timer`), §7 the first copy of the files and the first `deploy.sh`, §7.3
      the `generate-signing-key` command of OPS-07's entrypoint, §8 the forced command; nothing in it names a file that
      does not exist (derived)
- [x] WAITING_ON_USER W4, W5, W10, W11 point to the DEPLOYMENT steps they need; a new row only for an owner step not yet
      listed (derived)
- [x] Checks (plan §10). On this Mac: `sh -n` of both scripts, `deploy.sh --dry-run main`, `deploy.sh --dry-run 'x; rm
      -rf /'` (exit 2), `cloudflare-ips.sh --dry-run` (needs the network), `check-env-example.sh`. Need Docker (→ `Done
      (unverified: Docker)` here): on the work machine, `deploy.sh` against OPS-07's production compose started locally
      (`PLATFORM_DIR` a scratch folder, a local tag), once with an image that fails `/readyz` → rollback observed. The
      real VPS run waits on W4, W5, W10, W11 (derived)

## 4. Data and events

—

## 5. Security

The CI key can only run `deploy.sh` (forced command, no pty or forwarding), and `deploy.sh` accepts only a tag pattern.
No secret is written by any script; `.env` stays mode 600 on the VPS and is never copied off it. Port 443 and 80 open to
Cloudflare's ranges only; 22 key-only.

## 6. Frontend

—

## 7. Result

**Built:** `deploy/prod/deploy.sh`, `cloudflare-ips.sh`, `.env.example`, `systemd/cloudflare-ips.service` and `.timer`,
`test/check-env-example.sh`; `docs/DEPLOYMENT.md` §1, §4, §7, §8 brought in line; WAITING_ON_USER W4, W5, W10, W11 point
to their steps (no new row: every owner step was already listed).

**Ran on this Mac:**
- `sh -n` of the three scripts, `bash -n deploy.sh`: ok. YAML parse of `compose.prod.yml` with `ruby`: ok.
- `sh deploy/prod/test/check-env-example.sh`: 24 variables, all listed, none with a value.
- `deploy.sh --dry-run main` and `--dry-run` with `SSH_ORIGINAL_COMMAND=sha-0123abc`: every command printed, exit 0.
  `--dry-run 'x; rm -rf /'` and `sha-abc12` (too short): exit 2 before any action.
- `deploy.sh` for real against a stub `docker` on `PATH` and a scratch `PLATFORM_DIR`: success wrote `current-tag` and
  `previous-tag` and `IMAGE_TAG` in `.env`; a tag whose readiness failed (`READY_TIMEOUT=3`) ended with "rolled back to
  main", exit 1, `.env` and `current-tag` back on `main`. This proves the control flow, not Docker.
- `cloudflare-ips.sh --dry-run` against the network: 14 IPv4 and 6 IPv6 ranges, ufw and `DOCKER-USER` rules printed;
  with `CF_IPS_DIR` holding a line that is not a CIDR: exit 1, nothing changed.

**Deviations:**
- `PLATFORM_RATELIMIT_PER_SECOND` and `PLATFORM_RATELIMIT_BURST` were added to the `app` block of `compose.prod.yml`
  (defaults 20 and 40) so `.env.example` can list them and the check stays two-way; OPS-07's file otherwise untouched.
- `.env.example` omits the fixed values compose sets itself (`FILE_STORAGE_ROOT`, `JWT_SIGNING_KEYS_DIR`, the ports),
  because the check fails on a variable no compose file reads.
- `check-env-example.sh` also reads `deploy/backup/compose*.yml` when it exists (OPS-11 adds its variables there).
- `cloudflare-ips.sh` takes `CF_IPS_DIR` (lists from files) and `CF_IFACE` (the public interface, default from
  `ip route`) for tests and odd hosts; the `DOCKER-USER` rules live in an own chain `CF-WEB` (flushed and refilled on
  each run, one jump rule). The timer also fires 2 minutes after a boot, since these rules do not survive a reboot.
- The lock is `PLATFORM_DIR/.deploy.lock` with `flock -n` (exit 3 when held), or `.deploy.lock.d` without `flock`.
- `deploy.sh` also refreshes `systemd/` (and `backup/` when present) from the image.

**Unverified: Docker or the VPS** (work machine, `PLATFORM_DIR` a scratch folder with a filled `.env`, local tag):
- Success path: `docker build -f backend/Dockerfile -t ghcr.io/nguyenphamkhoi/edgefromzero-platform:main .`, make a scratch
  folder with a filled `.env` (LOCAL_DEVELOPMENT.md "Production stack locally" has one) and `current-tag`, and run
  `PLATFORM_DIR=<folder> sh deploy/prod/deploy.sh main`. `docker pull` of a local-only tag fails without a registry:
  push the image to a throwaway local registry (`docker run -d -p 5000:5000 registry:2`, `IMAGE=localhost:5000/platform`)
  and re-tag. Expected: `/readyz` ok, `current-tag` written, `previous-tag` after the second deploy.
- Rollback: an image tag whose app exits at start (for example `JWT_ACTIVE_KID` pointing at no key) with `READY_TIMEOUT=30`
  → "rolled back to <tag>", exit 1.
- `sudo sh cloudflare-ips.sh` on the VPS, then `ufw status` (rules commented `cloudflare`), `iptables -S DOCKER-USER`,
  and the DEPLOYMENT §7.6 curl test that port 443 times out outside Cloudflare.
- DEPLOYMENT §7 and §8 on the real VPS wait on W4, W5, W10, W11.

- Verified 2026-12-10 on the work machine (Windows, Git Bash, Docker 25): `check-env-example.sh` fixed for a repository path with spaces (31 variables, ok); `sh -n` of `deploy.sh` and `cloudflare-ips.sh`; `deploy.sh` against a throwaway `registry:2` (`IMAGE=localhost:5000/efz-platform`, scratch `PLATFORM_DIR`, filled test `.env`; Git Bash has no `flock`, so the lock-directory path ran): `main` deployed (SPA answers 200 through Caddy, `current-tag` main), `sha-aaaaaaa` deployed (`previous-tag` main), lock held exit 3, an image whose app exits at start with `READY_TIMEOUT=30` exit 1 and "rolled back to sha-aaaaaaa" with `.env` and `current-tag` back on it, `x; rm -rf /` exit 2, `--dry-run` exit 0; `compose.prod.yml --profile backup config` ok. Still waiting on W4, W5, W10, W11: `cloudflare-ips.sh` with `ufw`/`iptables` and DEPLOYMENT §7.6 on the VPS (its `--dry-run` ran on the Mac). The `:local` image first used was stale (its `compose.prod.yml` had `BOOTSTRAP_ADMIN_EMAIL` twice); rebuilt from HEAD, the file in the image is correct.
