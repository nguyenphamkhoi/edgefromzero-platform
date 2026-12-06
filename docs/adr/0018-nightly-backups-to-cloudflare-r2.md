# 0018. Nightly encrypted backups to Cloudflare R2, with a monthly restore test

- Status: Accepted
- Date: 2026-12-06
- Feature: OPS-11

## Context

Everything lives on one VPS: the database, the uploads and the signing keys. A disk failure or a mistake must not lose more
than a day. Cloudflare R2's free tier gives 10 GB and has no egress fees.

## Decision

1. A `backup` image (`deploy/backup/`: `postgres:16-alpine` plus `curl` and `openssl`, no other tool) runs nightly from a
   systemd timer on the host: `pg_dump -Fc` of `platform`, a `tar` of the `uploads` and `keys` volumes, each encrypted with
   `openssl enc -aes-256-cbc -pbkdf2 -iter 200000` and `BACKUP_PASSPHRASE`, uploaded to the R2 bucket with
   `curl --aws-sigv4 "aws:amz:auto:s3"` and the bucket's access key.
2. Retention: 14 daily and 6 monthly copies (the first backup of each month is copied under `monthly/`); older objects are
   deleted by the script (an R2 lifecycle rule is the alternative).
3. **Restore test**, monthly from a second timer: download the latest dump, decrypt, restore into a throwaway PostgreSQL
   container, run a row-count query per schema, compare with the counts the backup recorded, and mail the result to the
   owner through the SMTP settings (`curl --mail-from`).
4. Each run writes a status line (time, sizes, result) into `/opt/platform/backup-status`, which the admin dashboard shows.

## Consequences

- No new tool on the server besides the backup image; R2 costs nothing below 10 GB.
- The passphrase is the one secret that must also be kept off the server (the owner's password manager), or the backups
  are useless after a total loss.
- A restore after a VPS loss: DEPLOYMENT.md §9.
