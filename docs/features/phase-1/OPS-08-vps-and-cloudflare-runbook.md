# OPS-08 — VPS and Cloudflare runbook

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | deploy (+ `docs/DEPLOYMENT.md`) |
| Status | Planned |
| Depends on | OPS-07 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-08 |

## 1. Goal

The owner can take a rented VPS and the Cloudflare zone to a running beta by following one runbook whose every step
matches the files in `deploy/prod/`; a deploy is one script that pulls a tag, starts it and rolls back when it does not
come up.

## 2. API

—

## 3. Rules and acceptance criteria

- [ ] `docs/DEPLOYMENT.md` steps 1–8 complete and checked against the files; `deploy/prod/cloudflare-ips.sh` (ufw rules
      for Cloudflare ranges), `deploy/prod/deploy.sh <tag>` (pull, copy SPA files, up, wait for `/readyz`, roll back on
      failure), `deploy/prod/.env.example` with every variable and no value; the owner's steps listed in WAITING_ON_USER
- [ ] `deploy.sh` (POSIX `sh`, `set -eu`): the tag from `$1` or, under the forced SSH command, from
      `SSH_ORIGINAL_COMMAND`; only `main` or `sha-[0-9a-f]{7,40}` accepted, anything else exits 2 before any action
      (DEPLOYMENT §8); works in `PLATFORM_DIR` (default `/opt/platform`); one run at a time (`flock` on
      `PLATFORM_DIR/.deploy.lock`, or a lock directory when `flock` is missing) (derived)
- [ ] `deploy.sh` steps: `docker pull`; refresh `compose.prod.yml`, `Caddyfile`, `cloudflare-ips.sh` (and `backup/` once
      OPS-11 exists) from the image's `deploy-files` (OPS-07); a changed `deploy.sh` is written as `deploy.sh.new` and
      reported, never replaced while it runs; the SPA copied into the `web` volume with the image's `copy-web`;
      `IMAGE_TAG=<tag>` written into `.env`; `docker compose -f compose.prod.yml up -d --remove-orphans`; `/readyz`
      polled through `docker compose exec -T app curl -fsS localhost:8080/readyz` for up to 180 s (derived)
- [ ] Roll back on failure (pull, start or readiness): the same steps with the tag in `PLATFORM_DIR/current-tag` (SPA
      included), then exit 1 with "rolled back to <tag>"; success writes `current-tag` and `previous-tag`. Migrations
      are additive (CODING_RULES → expand–contract), so the older image runs on the newer schema (derived)
- [ ] `deploy.sh --dry-run <tag>` prints every command instead of running it (runs without Docker) (derived)
- [ ] `cloudflare-ips.sh` (run as root): downloads `https://www.cloudflare.com/ips-v4` and `-v6`; refuses an empty list
      or a line that is not a CIDR (the old rules stay); replaces the ufw rules commented `cloudflare` for TCP 443 and
      80 and mirrors them in the `DOCKER-USER` chain (Docker's published ports bypass ufw, DEPLOYMENT §5); `--dry-run`
      prints the rules; `deploy/prod/systemd/cloudflare-ips.service` and `.timer` (weekly) (derived, ADR 0016)
- [ ] `.env.example`: every variable of `compose.prod.yml` (OPS-11 adds those of the backup service), grouped with a
      comment each (meaning, how to generate it, the value to use where it is fixed, such as `TRUSTED_PROXY_HEADER` =
      `CF-Connecting-IP`), every value empty; `deploy/prod/test/check-env-example.sh` fails when a `${VAR}` of a compose
      file is missing from it or it lists a variable no file uses (derived)
- [ ] DEPLOYMENT.md brought in line with the files: §1 tree (`current-tag`, `systemd/`), §4 the timer install
      (`systemctl enable --now cloudflare-ips.timer`), §7 the first copy of the files and the first `deploy.sh`, §7.3
      the `generate-signing-key` command of OPS-07's entrypoint, §8 the forced command; nothing in it names a file that
      does not exist (derived)
- [ ] WAITING_ON_USER W4, W5, W10, W11 point to the DEPLOYMENT steps they need; a new row only for an owner step not yet
      listed (derived)
- [ ] Checks (plan §10). On this Mac: `sh -n` of both scripts, `deploy.sh --dry-run main`, `deploy.sh --dry-run 'x; rm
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
