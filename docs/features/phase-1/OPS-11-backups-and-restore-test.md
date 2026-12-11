# OPS-11 — Backups and restore test

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | deploy (`deploy/backup/`) |
| Status | Done |
| Depends on | OPS-07 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-11 |

## 1. Goal

Every night the database, the uploads and the signing keys leave the VPS encrypted for Cloudflare R2, and every month a
restore of the latest dump proves they can be read back; both run locally against a fake S3 target while R2 does not
exist (W6).

## 2. API

—

## 3. Rules and acceptance criteria

- [x] `deploy/backup/` image and scripts (ADR 0018); nightly encrypted `pg_dump`, uploads and keys to R2 with retention
      14 daily / 6 monthly; monthly restore test that compares row counts and mails the result; both tested locally
      against a fake S3 endpoint (a local `nginx` PUT target or `--dry-run`) and documented
- [x] Fake target (plan §5): `deploy/backup/test/fake-s3.mjs`, Node without dependencies, an S3 subset on one port with
      files in a temporary folder: PUT, GET, HEAD, DELETE, ListObjectsV2 (`?list-type=2&prefix=`), copy (PUT with
      `x-amz-copy-source`); it refuses a request without an `AWS4-HMAC-SHA256` authorisation for the expected access key
      id and `x-amz-content-sha256` (the signature itself is not verified) (derived)
- [x] `deploy/backup/Dockerfile`: `postgres:16.x-alpine` pinned plus `curl` and `openssl`, nothing else; scripts in
      `/backup`; runs as user `postgres` (derived, ADR 0018 point 1)
- [x] `lib.sh` (POSIX `sh`, shared): configuration check (`R2_ENDPOINT`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`,
      `R2_BUCKET`, `BACKUP_PASSPHRASE`; a missing one stops with its name, never its value), `encrypt`/`decrypt`
      (`openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -pass env:BACKUP_PASSPHRASE`), `s3_put`, `s3_get`, `s3_list`,
      `s3_copy`, `s3_delete` with `curl --aws-sigv4 "aws:amz:auto:s3"` (derived)
- [x] `backup.sh`: in one exported snapshot, the row count of every table of the six schemas (`counts.tsv`) and `pg_dump
      -Fc --snapshot=…` of `platform`; a `tar` of the `uploads` and `keys` volumes (mounted read-only); each encrypted
      and uploaded as `daily/<yyyy-MM-dd>/{db.dump.enc,uploads.tar.enc,keys.tar.enc,counts.tsv}`; when
      `monthly/<yyyy-MM>/` is empty, the day's objects are copied there; then retention deletes `daily/` older than 14
      days and `monthly/` older than 6 months; a status line (time, sizes, result) into `/status/backup-status`
      (DEPLOYMENT §9); any failure exits non-zero and writes a failed status line (derived, ADR 0018 points 2 and 4)
- [x] `backup.sh --dry-run`: the configuration check, the listing and the retention computed against the target, and the
      object keys it would write, all printed; no dump, no tar, nothing written or deleted (runs without Docker)
      (derived)
- [x] `restore-test.sh`: downloads and decrypts the latest daily dump and its `counts.tsv`, starts a throwaway
      PostgreSQL 16 inside its own container (`initdb` in a temporary folder, a Unix socket only), `pg_restore`, counts
      every table, compares with `counts.tsv`; mails "Restore test passed/failed" with the differing tables to
      `BACKUP_REPORT_EMAIL` through the app's SMTP settings (`curl --mail-from`, `smtps://` on 465); `--keep` leaves the
      restored database running for a manual copy (DEPLOYMENT §9) (derived, ADR 0018 point 3)
- [x] `fetch.sh latest|<yyyy-MM-dd>`: downloads and decrypts the three objects of a day into `/restore` (DEPLOYMENT §9,
      restore after losing the VPS) (derived)
- [x] `compose.prod.yml` (OPS-07) gets a `backup` service under `profiles: [backup]` (never started by `up`), built on
      the VPS from `./backup` (the files `deploy.sh` takes from the image, OPS-08), so no second GHCR package is needed
      (GHCR 500 MB); it reaches `postgres` on the compose network with `PGPASSWORD`, mounts `uploads` and `keys`
      read-only and `./backup-status` (touched by `deploy.sh`), and gets the R2, passphrase, `BACKUP_REPORT_EMAIL` and
      `MAIL_*` variables (derived)
- [x] `deploy/backup/systemd/platform-backup.service` + `.timer` (daily 03:00 UTC) and `platform-restore-test.service` +
      `.timer` (the 1st, 04:00 UTC), each `docker compose -f /opt/platform/compose.prod.yml run --rm backup <script>`;
      DEPLOYMENT §9 gets the install commands; `.env.example` gets `R2_*`, `BACKUP_PASSPHRASE`, `BACKUP_REPORT_EMAIL`
      (derived)
- [x] Documented: DEPLOYMENT §9 (timers, `fetch.sh`, `--keep`) and LOCAL_DEVELOPMENT.md section "Backups locally" (start
      `fake-s3.mjs`, the variables, `--dry-run`, the full run with the `app` profile of `deploy/compose.yml` and
      `R2_ENDPOINT=http://host.docker.internal:<port>`) (derived)
- [x] Checks (plan §10). On this Mac: `sh -n` of every script; `deploy/backup/test/upload-test.sh` (node `fake-s3.mjs` +
      curl + openssl): encrypt → put → list → get → decrypt equals the original, copy, retention over objects with
      planted dates deletes exactly the expired ones, a wrong passphrase fails; `backup.sh --dry-run` against
      `fake-s3.mjs`. Need Docker (→ `Done (unverified: Docker)` here): the image build, a real `backup.sh` against the
      local stack and `fake-s3.mjs`, then `restore-test.sh` → counts equal and the mail in Mailpit (plan §6 step 15).
      The R2 run waits on W6 (derived)

## 4. Data and events

No migration and no event: the backup reads the database with `pg_dump` and a count query, and never writes to it.

## 5. Security

Everything leaves the VPS encrypted; the passphrase is also kept off the VPS (W6, the owner's password manager). The R2
token is limited to the one bucket. Scripts never print a secret or a key (`set -x` is not used); the plaintext dump
exists only in the container's temporary folder and is removed on exit (`trap`).

## 6. Frontend

—

## 7. Result

Built on the home Mac without Docker, in lite mode (slice D).

**Files:** `deploy/backup/{Dockerfile,lib.sh,backup.sh,restore-test.sh,fetch.sh}`, `deploy/backup/systemd/platform-{backup,restore-test}.{service,timer}`,
`deploy/backup/test/{fake-s3.mjs,upload-test.sh}`; a `backup` service (profile `backup`) in `deploy/prod/compose.prod.yml`;
`backend/Dockerfile` copies `deploy/backup/` to `/app/deploy/backup/` (so `deploy-files` carries it); DEPLOYMENT §9 and
LOCAL_DEVELOPMENT "Backups locally". No migration, no event, no new library.

**Checks run here:** `sh -n` and `bash -n` on every script: ok. `sh deploy/backup/test/upload-test.sh` (node + curl +
openssl, `fake-s3.mjs`): 14 checks ok (encrypt/put/list/get/decrypt, copy, wrong passphrase, wrong access key refused,
retention deletes exactly the expired objects, year-crossing cutoffs, `backup.sh --dry-run` writes nothing and names a
missing variable). YAML parse of `compose.prod.yml`: ok.

**Unverified: Docker** (run on the work machine; the R2 run waits on W6):
`docker build -t efz-backup deploy/backup`; then the full run of LOCAL_DEVELOPMENT "Backups locally" (`backup.sh` against
`fake-s3.mjs`, then `restore-test.sh`: counts equal and the mail in Mailpit); `docker compose -f deploy/prod/compose.prod.yml
config` with the backup profile; `docker build -f backend/Dockerfile .` then `docker run --rm <image> deploy-files | tar -t`
lists `backup/`.

**Deviations:**
- The image user is `backup` (uid 10001, the app's uid), not `postgres`: the signing keys are mode 600 owned by uid 10001, so
  `postgres` (uid 70) could not read them. `initdb` still runs as non-root.
- Base image `postgres:16.4-alpine` (the version `compose.prod.yml` pins).
- The mail uses `smtps://` when `MAIL_SSL=true`, plain `smtp://` otherwise (Mailpit locally), from the app's `MAIL_*`.
- `compose.prod.yml` also mounts `./restore:/restore` for `fetch.sh` (DEPLOYMENT §9 creates it, then deletes it).
- `--keep` keeps the container alive (sleep loop) until it is stopped; the database socket is `/tmp/restore-pg/sock`.
- Date arithmetic is done in shell (`lib.sh`), since BusyBox and macOS `date` differ; `BACKUP_TODAY` overrides the clock in tests.
- Listing reads one page (1000 keys), far above 14 daily + 6 monthly sets of four objects.

**Follow-ups for OPS-08 (`deploy.sh`, `.env.example`):** `deploy.sh` extracts `/app/deploy/backup/` from the `deploy-files`
tar to `/opt/platform/backup/` (the compose build context), runs `touch backup-status && chmod 666 backup-status` and
`mkdir -p restore` (mode 777 only while a restore runs is fine; DEPLOYMENT §9 creates it) and must not start the profile
`backup`. `.env.example`: `R2_ENDPOINT`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`, `R2_BUCKET`, `BACKUP_PASSPHRASE`,
`BACKUP_REPORT_EMAIL` (and the existing `POSTGRES_PASSWORD`, `MAIL_*`, which the backup service reads).

- Verified 2026-12-10 on the work machine (Windows, Git Bash, Docker 25): `docker build -t efz-backup deploy/backup` ok; with the `app` profile stack of `deploy/compose.yml` up and `fake-s3.mjs` on port 9090, `backup.sh` exit 0 (`daily/2026-12-10/` four objects, copied to `monthly/2026-12/`, status line ok) and `restore-test.sh` exit 0 ("Restored daily/2026-12-10: 42 tables, every row count equals counts.tsv", mail "Restore test passed" in Mailpit); `compose.prod.yml --profile backup config` ok; `deploy-files | tar -t` lists `backup/` (known); `upload-test.sh` all 14 checks ok (slow on Windows: two earlier runs ended "fake-s3.mjs did not start" within its 10 s wait, then green three times). The R2 run waits on W6.
