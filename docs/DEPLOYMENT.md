# EdgeFromZero platform — Deployment runbook (VPS + Cloudflare)

> How the platform gets from `main` to `https://beta.edgefromzero.com` (Phase 1) and to `https://edgefromzero.com`
> (Phase 4). Decisions: ADR 0016 (VPS, Cloudflare), ADR 0017 (CI/CD), ADR 0018 (backups), ADR 0021 (cut-over). The files
> named here (`deploy/prod/*`, `deploy/backup/*`, `.github/workflows/*`) are written by Phase 1 (OPS-07 – OPS-11); Phase 1
> checks every step below against them. Steps marked **owner** need the owner's account, money or a secret and are listed
> in [WAITING_ON_USER.md](WAITING_ON_USER.md).

## 1. What runs where

| Where | What |
|---|---|
| Cloudflare (free plan) | DNS zone `edgefromzero.com`, proxy, TLS to visitors, Origin CA certificate, R2 bucket `edgefromzero-backups` |
| VPS (2 vCPU / 4 GB / 40 GB, Ubuntu 24.04 LTS) | Docker Compose project `platform` in `/opt/platform`: `caddy`, `app`, `postgres`; the `backup` image run by systemd timers |
| GitHub | Private repository `nguyenphamkhoi/edgefromzero-platform`, Actions, GHCR image `ghcr.io/nguyenphamkhoi/edgefromzero-platform` |
| Resend | SMTP for all email, domain `edgefromzero.com` verified |
| The owner's password manager | `BACKUP_PASSPHRASE`, `TOTP_ENCRYPTION_KEY`, the admin's TOTP recovery codes, the R2 keys (copies) |

```text
/opt/platform/
├── compose.prod.yml   Caddyfile   old-site-redirects.caddy   .env (mode 600)   deploy.sh   cloudflare-ips.sh
├── systemd/           (cloudflare-ips.service and .timer; backup timers once OPS-11 exists)
├── certs/origin.pem  certs/origin.key   (Cloudflare Origin CA, mode 600)
├── current-tag  previous-tag   (written by deploy.sh)
├── backup-status  restore-status   (status lines of the last backup and restore test; written by the backup service,
│                                   read-only in the app for the admin dashboard)
└── (volumes: pgdata, uploads, keys, web, caddy-data)
```

## 2. Before you start (owner)

1. A Hetzner Cloud account (or another provider with the same size and price) with a payment method.
2. Access to the Cloudflare account that holds the `edgefromzero.com` zone.
3. A Resend account; the GitHub account `nguyenphamkhoi`.
4. An SSH key pair on your machine for yourself (`ssh-keygen -t ed25519 -C owner`).

## 3. Create the VPS (owner)

1. Hetzner Cloud → new project `edgefromzero` → Add server: location closest to the readers (Falkenstein, Nuremberg,
   Helsinki or Ashburn), image Ubuntu 24.04, type **CX22** (2 vCPU, 4 GB, 40 GB), public IPv4 and IPv6, your SSH key, name
   `platform-1`. About 4.5 EUR a month with IPv4.
2. Note the IPv4 and IPv6 addresses (they go into `VPS_HOST` and the DNS records).
3. Hetzner → Firewalls → create `platform-fw`: inbound TCP 22 from anywhere; TCP 443 and 80 from Cloudflare's ranges
   (`https://www.cloudflare.com/ips-v4`, `https://www.cloudflare.com/ips-v6`); nothing else. Apply it to `platform-1`.

## 4. Harden the server (owner, about 20 minutes)

Run as root over SSH once, then never again as root:

```bash
adduser --disabled-password --gecos "" deploy
usermod -aG docker deploy           # after step 5
mkdir -p /home/deploy/.ssh && cp ~/.ssh/authorized_keys /home/deploy/.ssh/ && chown -R deploy: /home/deploy/.ssh
sed -i 's/^#\?PasswordAuthentication .*/PasswordAuthentication no/; s/^#\?PermitRootLogin .*/PermitRootLogin no/' /etc/ssh/sshd_config
systemctl restart ssh
apt update && apt -y upgrade && apt -y install unattended-upgrades ufw
dpkg-reconfigure -plow unattended-upgrades
timedatectl set-timezone UTC
```

Then `ufw default deny incoming`, `ufw allow 22/tcp`, and `sh /opt/platform/cloudflare-ips.sh` (after step 7) adds 443 and
80 for Cloudflare's ranges only (it also mirrors them in Docker's `DOCKER-USER` chain, step 5); `ufw enable`. Install the
timer once the files are on the server (step 7.1): `cp /opt/platform/systemd/cloudflare-ips.* /etc/systemd/system/ &&
systemctl daemon-reload && systemctl enable --now cloudflare-ips.timer` (as root). It re-runs `cloudflare-ips.sh` two
minutes after a boot and weekly; `sh cloudflare-ips.sh --dry-run` prints the rules without changing anything.

## 5. Install Docker (owner)

Docker Engine and the Compose plugin from Docker's apt repository (`https://docs.docker.com/engine/install/ubuntu/`). In
`/etc/docker/daemon.json`: `{"log-driver": "local", "log-opts": {"max-size": "20m", "max-file": "5"}}`. Only Caddy publishes
ports; Compose binds them so ufw applies (the compose file publishes `443` and `80` only, and `DOCKER-USER` rules from
`cloudflare-ips.sh` mirror the ufw ranges).

## 6. Cloudflare (owner)

1. **SSL/TLS → Overview:** mode **Full (strict)**. **Edge certificates:** Always use HTTPS on, minimum TLS 1.2,
   HSTS later (after the cut-over is stable).
2. **SSL/TLS → Origin Server → Create certificate:** RSA 2048, hostnames `edgefromzero.com`, `*.edgefromzero.com`,
   validity 15 years. Save the certificate as `/opt/platform/certs/origin.pem` and the key as `origin.key` (mode 600,
   owner `deploy`). The key is shown once.
3. **DNS:** add `A beta → <IPv4>` and `AAAA beta → <IPv6>`, **proxied** (orange cloud). The apex and `www` stay on Pages
   until Phase 4 (§10).
4. **R2:** create bucket `edgefromzero-backups` (location hint near the VPS); R2 → Manage API tokens → create a token with
   *Object Read & Write* on that bucket only. Note the access key id, secret and the account's S3 endpoint
   (`https://<account-id>.r2.cloudflarestorage.com`).
5. **Resend:** add domain `edgefromzero.com`, add its SPF, DKIM and return-path records in Cloudflare DNS (DNS only, grey
   cloud), wait for "verified", create an API key with *sending access*. Sender: `EdgeFromZero <hello@edgefromzero.com>`.

## 7. Server files and the first start

1. `mkdir -p /opt/platform/certs && chown -R deploy: /opt/platform`. From your clone, copy `deploy/prod/compose.prod.yml`,
   `Caddyfile`, `old-site-redirects.caddy`, `deploy.sh`, `cloudflare-ips.sh`, `.env.example` and the folder `systemd/` to
   `/opt/platform` (the first time by `scp -r`); later `deploy.sh` keeps the compose file, Caddyfile,
   `old-site-redirects.caddy`, `cloudflare-ips.sh` and `systemd/` current from the image. `old-site-redirects.caddy` holds
   the reviewed `301`s for old addresses (MIG-02), imported by the Caddyfile and mounted read-only next to it; change it in
   the repository (one line per red row of the URL comparison, W18), never on the server, where the next deploy would
   overwrite it. A changed `deploy.sh` arrives as `deploy.sh.new`: read it and `mv deploy.sh.new deploy.sh`. Run `chmod +x deploy.sh cloudflare-ips.sh`,
   then `sudo sh cloudflare-ips.sh` and the timer install of §4 now.
2. `cp .env.example .env && chmod 600 .env` and fill every variable (`deploy/prod/.env.example` lists them with comments):
   `DOMAIN=beta.edgefromzero.com`, `APP_PUBLIC_URL=https://beta.edgefromzero.com`, `SITE_BETA=true`, `REDIRECT_HOSTS`
   empty until the cut-over (§10), database password
   (`openssl rand -base64 32`), `TOTP_ENCRYPTION_KEY` (`openssl rand -base64 32`), `JWT_ACTIVE_KID`, the SMTP settings
   (Resend), `MAIL_DAILY_LIMIT=90`, `BOOTSTRAP_ADMIN_EMAIL`, the OAuth client ids and secrets (when they exist), the R2
   settings and `BACKUP_PASSPHRASE` (`openssl rand -base64 48`, also into the password manager).
3. Signing key: `docker run --rm -v platform_keys:/keys ghcr.io/nguyenphamkhoi/edgefromzero-platform:main
   generate-signing-key <kid>` (a command of the app image's entrypoint; add `--if-missing` to make a rerun harmless)
   creates `/keys/<kid>.pem`; put the same `<kid>` into `JWT_ACTIVE_KID`. Pull the image first (step 4), or run this
   after `docker login`.
4. GHCR pull: create a GitHub fine-grained token with *read packages* only, then
   `echo <token> | docker login ghcr.io -u nguyenphamkhoi --password-stdin` as `deploy`.
5. `sh deploy.sh main` (add `--dry-run` first to read the commands): pulls the image, refreshes the server files, copies the
   SPA into the `web` volume (`copy-web`), writes `IMAGE_TAG` into `.env`, starts the stack and waits up to 180 s for
   `/readyz`. When the new image does not come up, it starts the tag in `current-tag` again and exits 1 with "rolled back
   to <tag>"; on success it writes `current-tag` and `previous-tag`. Only one run at a time (exit 3 otherwise); a tag
   other than `main` or `sha-<7 to 40 hex digits>` exits 2 before any action.
6. Check: `curl -sI https://beta.edgefromzero.com` → 200 through Cloudflare; `curl -sk --resolve
   beta.edgefromzero.com:443:<IPv4> https://beta.edgefromzero.com` from your machine **times out** (only Cloudflare
   reaches 443); the bootstrap Administrator receives the invitation email; log in, set the password, set up TOTP.

## 8. Continuous deployment (owner sets the secrets once)

1. On your machine: `ssh-keygen -t ed25519 -f ci_deploy -C ci-deploy -N ""`.
2. On the VPS, append to `/home/deploy/.ssh/authorized_keys`:
   `command="/opt/platform/deploy.sh",no-port-forwarding,no-agent-forwarding,no-X11-forwarding,no-pty ssh-ed25519 AAAA… ci-deploy`
   (`deploy.sh` reads the tag from `SSH_ORIGINAL_COMMAND` and accepts only `sha-[0-9a-f]{7,40}` or `main`; anything else
   exits 2 before any action). The CI key runs nothing else.
3. GitHub → repository → Settings → Secrets and variables → Actions: `VPS_HOST` (the IPv4), `VPS_SSH_KEY` (the content of
   `ci_deploy`), `VPS_KNOWN_HOSTS` (`ssh-keyscan -t ed25519 <IPv4>`). Delete the local `ci_deploy` file afterwards.
4. From then on: a push to `main` → `ci.yml` → `deploy.yml` → beta in about 10 minutes. The deploy job writes the tag it
   deployed into the run summary.

## 9. Backups and restores

- **Nightly** (systemd timer `platform-backup.timer`, 03:00 UTC): `docker compose run --rm backup backup.sh` → encrypted
  `pg_dump`, uploads and keys to R2 (ADR 0018); `/opt/platform/backup-status` updated. Retention: 14 daily, 6 monthly.
- **Monthly** (`platform-restore-test.timer`, the 1st at 04:00 UTC): `restore-test.sh` restores the latest dump into a
  throwaway container, compares row counts, mails the result to `BACKUP_REPORT_EMAIL`; `/opt/platform/restore-status`
  updated. The admin dashboard (ADM-03) shows both status lines (`<UTC time> backup|restore <ok|failed> <detail>`); the
  app mounts them read-only (`BACKUP_STATUS_FILE`, `RESTORE_STATUS_FILE`, fixed in `compose.prod.yml`).
- **Install the timers** (once, as root, after step 7.5; `deploy.sh` has put `backup/` next to `compose.prod.yml`):

  ```bash
  cd /opt/platform && touch backup-status restore-status && chmod 666 backup-status restore-status
  docker compose -f compose.prod.yml --profile backup build backup
  cp backup/systemd/platform-*.service backup/systemd/platform-*.timer /etc/systemd/system/
  systemctl daemon-reload && systemctl enable --now platform-backup.timer platform-restore-test.timer
  systemctl start platform-backup.service          # first backup now; journalctl -u platform-backup shows the log
  ```

  Check without writing anything: `docker compose -f compose.prod.yml run --rm backup backup.sh --dry-run`.
- **Restore after losing the VPS** (target: 2 hours): steps 3–7 on a new server, but before step 7.5:
  `mkdir -p restore && chmod 777 restore`, then `docker compose -f compose.prod.yml run --rm backup fetch.sh latest`
  (or `fetch.sh <yyyy-MM-dd>`) writes `restore/db.dump`, `uploads.tar`, `keys.tar`, `counts.tsv` (the passphrase comes
  from the password manager); `pg_restore --no-owner -d platform` into the empty `postgres`, untar uploads and keys into
  their volumes; delete `restore/`; then `deploy.sh <last deployed tag>`; then point the `beta` (and later apex) DNS
  records at the new IP.
- **Restore one table or a mistake:** `docker compose -f compose.prod.yml run --rm --name restore-keep backup
  restore-test.sh --keep` restores the latest dump into a scratch database and leaves it running; in a second terminal
  `docker exec -it restore-keep psql -h /tmp/restore-pg/sock -U platform platform`, copy the rows by hand, then stop the
  container (`docker stop restore-keep`); audit the action.
- **Restore drill** (MIG-05): the steps of "Restore after losing the VPS", timed, on a local copy of the production stack
  with the fake S3 target in place of R2: `sh deploy/backup/test/restore-drill.sh` (after `sh deploy/e2e/stack.sh up`;
  LOCAL_DEVELOPMENT.md, "Launch stack"). It backs up the running stack, restores into a second compose project with
  empty volumes (`fetch.sh latest`, uploads and keys untarred, `pg_restore --no-owner`), compares every table's row count
  with `counts.tsv` and starts the app on the restored data until `/readyz` answers.

  | Date | Where | Data | Backup | Restore (fetch to a ready app) | Result |
  |---|---|---|---|---|---|
  | 2026-12-12 | Locally, fake S3 target | A fresh launch stack: 103 tables, a 232 kB encrypted dump | 1 s | 19 s | Row counts equal, app ready |
  | 2026-12-12 | Locally, fake S3 target (Phase 4 close) | The close's launch stack with the fixture posts, images and Kit subscribers imported: 103 tables, a 240 kB encrypted dump | 1 s | 25 s | Row counts equal, app ready |

  The drill from the real R2 backup on a scratch VPS (W19) adds its line here; the 2-hour target above includes the new
  server's steps 3–7, which the local drill does not time.

## 10. Cut-over from Cloudflare Pages (Phase 4, owner, about 1 hour)

The domain `edgefromzero.com` moves from the static blog on Cloudflare Pages to the VPS (ADR 0021, Phase 4 decision 23,
MIG-06). Work through the boxes in order; the switch itself takes about 15 minutes, the checks 15 more, and a rollback
5 minutes for the next 30 days. The phase close rehearses it on a machine with Docker (LOCAL_DEVELOPMENT.md, "Cut-over
rehearsal").

After the switch three host names reach the VPS: the **apex** `edgefromzero.com` (`DOMAIN`) serves the site, and the
**redirect hosts** `www.edgefromzero.com` and `beta.edgefromzero.com` (`REDIRECT_HOSTS`) answer every request with `301`
to the same path and query on the apex (a second site block of the Caddyfile, marked `# MIG-06`; the target host is fixed
in the Caddyfile, so it is no open redirect). Before the switch `REDIRECT_HOSTS` is empty and Caddy uses the inert name
`redirect.invalid`.

### Step 0: preconditions (the day before)

- [ ] MIG-01 – MIG-06 are `Done`, Phase 4 is merged into `main` and running on beta (`cat /opt/platform/current-tag`).
- [ ] The post import has run on beta (WAITING_ON_USER W17): the dry run is clean and every post and Series is there.
- [ ] The URL comparison is green and its report kept (W18):
      `sh scripts/compare-urls.sh https://edgefromzero.com https://beta.edgefromzero.com --expected-redirects
      deploy/prod/old-site-redirects.caddy --report url-report-beta.md`.
- [ ] The Kit subscribers are imported on beta (L1).
- [ ] The launch check of beta is green, the privacy page included (W15): `sh deploy/prod/test/check-launch.sh
      https://beta.edgefromzero.com`. It blocks logins from your address for 15 minutes; run it when you are not about to
      log in.
- [ ] The latest nightly backup and the latest restore test passed (the admin dashboard shows both lines `ok`).
- [ ] The Origin CA certificate covers the apex and every subdomain: on the VPS `openssl x509 -in
      /opt/platform/certs/origin.pem -noout -ext subjectAltName` lists `edgefromzero.com` and `*.edgefromzero.com`
      (§6 step 2). If not, create a new one with both names and replace the two files before the switch.
- [ ] The OAuth clients have the apex callbacks (L3): `https://edgefromzero.com/api/v1/auth/oauth/google/callback` in
      the Google client (keep the beta one), `https://edgefromzero.com/api/v1/auth/oauth/github/callback` for the GitHub
      OAuth app (if it holds only one callback URL, replace the beta one at the switch, step 2 below).
- [ ] A short cut-over notice for the newsletter is drafted (sent after the checks).
- [ ] The Pages project's own address answers: `curl -sI https://<project>.pages.dev/` → `200`. Note `<project>`; it is
      the old base of the checks and the rollback target.
- [ ] Cloudflare → DNS: take a screenshot of the current records of `edgefromzero.com` and `www`, for the rollback.

### The switch (about 15 minutes)

1. [ ] Take a fresh backup: `sudo systemctl start platform-backup.service`, then `cat /opt/platform/backup-status` shows
   `ok` with the current time.
2. [ ] On the VPS, keep the beta settings and change four lines of `/opt/platform/.env`:

   ```bash
   cd /opt/platform && cp -p .env .env.beta
   # edit .env:
   DOMAIN=edgefromzero.com
   APP_PUBLIC_URL=https://edgefromzero.com
   SITE_BETA=false
   REDIRECT_HOSTS="www.edgefromzero.com beta.edgefromzero.com"
   ```

   No host of `REDIRECT_HOSTS` may equal `DOMAIN` (Caddy refuses to start with two site blocks for one name). Then
   `sh deploy.sh "$(cat current-tag)"`; `docker compose -f compose.prod.yml logs --since 2m caddy` shows no error. From
   here until step 4, `beta.edgefromzero.com` already sends visitors to the apex, which still shows the static site:
   keep the next steps quick. A GitHub OAuth app with one callback URL: set it to the apex one now.
3. [ ] Cloudflare → Workers & Pages → the blog's Pages project → Custom domains: **remove** `edgefromzero.com` and
   `www.edgefromzero.com`. Keep the project and its `*.pages.dev` address (ADR 0021).
4. [ ] Cloudflare → DNS: delete the apex and `www` records that pointed at Pages (if removing the custom domains left
   them), then add `A @ → <IPv4>`, `AAAA @ → <IPv6>` and `CNAME www → edgefromzero.com`, all **proxied**. The `beta`
   records stay as they are.
5. [ ] Cloudflare → Caching → Configuration → **Purge everything**.

### Checks within 15 minutes

- [ ] From your clone of the platform repository, at the deployed commit:
      `sh scripts/check-cutover.sh https://edgefromzero.com https://<project>.pages.dev`. One line per check; it exits
      `0` only when all pass:
  - the URL comparison of the static site (now only at its Pages address) against the apex, with the reviewed redirects;
    the report's path is printed: keep it with the beta report;
  - `/rss.xml` is RSS 2.0 with items whose links start with `https://edgefromzero.com/`;
  - the feed's first three posts carry `og:title`, `og:image` and a canonical link on the apex, without `X-Robots-Tag`;
  - `https://www.edgefromzero.com/x` and `https://beta.edgefromzero.com/x` answer `301` to `https://edgefromzero.com/x`;
  - `robots.txt` allows crawling and names `https://edgefromzero.com/sitemap.xml`; `/` sends no `X-Robots-Tag`;
  - the launch check in its indexing mode (`check-launch.sh https://edgefromzero.com --expect-indexing`).
- [ ] `/rss.xml` opens in a feed reader; a post link pasted into a chat app shows its title and image.
- [ ] Register a test account and log in; log in with Google and with GitHub; log in as the Administrator (TOTP).
- [ ] Ask for a password reset of your own account: the email's link starts with `https://edgefromzero.com/`.
- [ ] The admin dashboard shows no dead letters and both backup lines.
- [ ] Send the cut-over notice to the newsletter.

Any red line that a fix in minutes does not turn green: roll back (next section), then find the cause on beta.

### Rollback (5 minutes, possible for 30 days)

1. [ ] Cloudflare → DNS: delete `A @`, `AAAA @` and `CNAME www`.
2. [ ] Workers & Pages → the Pages project → Custom domains: add `edgefromzero.com` and `www.edgefromzero.com` again
   (Cloudflare creates their records).
3. [ ] Caching → Purge everything.
4. [ ] On the VPS: `cd /opt/platform && cp -p .env.beta .env && sh deploy.sh "$(cat current-tag)"`: beta again
   (`DOMAIN=beta.edgefromzero.com`, `SITE_BETA=true`, no redirect hosts). A GitHub OAuth app with one callback URL:
   the beta one again.

The static site is exactly as it was (ADR 0021). Posts written on the platform since the switch are not on it: they stay
in the database and are hidden from the public until the next switch.

### After 30 days without a rollback

- [ ] HSTS on in Cloudflare (L5), only now: a policy that browsers hold cannot be taken back, so it waits until the
      switch is final. Caddy's own `Strict-Transport-Security` header on the apex stays as it is.
- [ ] Archive the Pages project, or delete it (ADR 0021); `.env.beta` on the VPS can go.
- [ ] Close the Kit account after the first newsletter sent from the platform (L4).
- [ ] Keep the `beta` DNS records: old bookmarks and links keep answering `301` to the apex.

### What changes for members and readers

- Members sign in again once: the refresh cookie belongs to the beta host (path `/api/v1/auth`), and the apex is another
  site for the browser.
- Links in emails sent before the switch (verification, reset, invitation, unsubscribe) point at beta and keep working:
  the `301` keeps the path and the query, and the browser keeps the `#token=…` fragment.
- The old blog's comments stay where they are, as GitHub Discussions; they are not imported (ADR 0020).
- Posts written on the platform during the 30 days are not on the static site: a rollback hides them until the platform
  is back (ADR 0021).
- The static site's subscribe form stops being used with the switch; new subscribers sign up on the platform.

## 11. Day-to-day operations

| Task | How |
|---|---|
| Deploy a specific version | `ssh deploy@<host> sha-<short>` (the forced command), or re-run the deploy workflow |
| Roll back | `ssh deploy@<host> sha-<previous>`; database migrations are additive (expand–contract), so an older image runs on a newer schema |
| Logs | `docker compose -f compose.prod.yml logs --since 1h app` (JSON; `| jq` to read) |
| Disk | `df -h`, `docker system df`; uploads quota per user in site settings |
| Rotate the JWT key | `generate-signing-key <new-kid>`, set `JWT_ACTIVE_KID`, deploy; the old key retires by itself (ADR 0005) |
| Reset the only admin's TOTP | `docker compose exec postgres psql -U platform -d platform -c "DELETE FROM identity.totp_factors WHERE user_id = '<id>'"`, then log in and set it up again; write down why |
| Update Cloudflare ranges | Automatic weekly; by hand: `sh cloudflare-ips.sh` |
| OS updates | Automatic security updates; `apt upgrade` and a reboot monthly, after the backup |

## 12. Monthly cost

About 6 USD: ARCHITECTURE §12.
