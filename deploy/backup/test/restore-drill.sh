#!/bin/sh
# Restore drill (MIG-05, Phase 4 decision 20): a timed restore of the running local production stack from its backup,
# with the fake S3 target of OPS-11 in place of R2 (the drill from R2 on a scratch VPS is WAITING_ON_USER W19).
#   sh deploy/backup/test/restore-drill.sh        (from the repository root, after deploy/e2e/stack.sh up)
# Steps: the fake S3 target in a container on the stack's network; backup.sh against the stack; a second compose project
# with empty volumes; fetch.sh latest; the uploads and the signing keys untarred into the new volumes; pg_restore
# --no-owner into the new database; the row counts compared with the backup's counts.tsv; the app started on the restored
# data (--wait, then /readyz). Prints the backup time and the restore time (fetch to a ready app). Nothing outside the
# second project, the fake target's container and a temporary folder is written; all three are removed at the end.
# Variables: E2E_PROJECT (efz-e2e) the running stack; DRILL_PROJECT (efz-drill) the restored one; BACKUP_IMAGE (when
# unset, built from deploy/backup); KEEP_DRILL=1 leaves the restored project running (stop it with
# "E2E_PROJECT=efz-drill sh deploy/e2e/stack.sh down").
# Exit: 0 counts equal and the restored app ready, 1 otherwise.
set -eu

cd "$(dirname "$0")/../../.."
stack="${E2E_PROJECT:-efz-e2e}"
drill="${DRILL_PROJECT:-efz-drill}"
s3="${drill}-fake-s3"
pg_password=$(sed -n 's/^POSTGRES_PASSWORD=//p' deploy/e2e/e2e.env)
s3_env="-e R2_ENDPOINT=http://$s3:9090 -e R2_ACCESS_KEY_ID=fake-access-key -e R2_SECRET_ACCESS_KEY=drill-only
  -e R2_BUCKET=edgefromzero-backups -e BACKUP_PASSPHRASE=drill-only"

log() { printf '%s %s\n' "$(date -u +%H:%M:%S)" "$*"; }
die() { log "ERROR: $*" >&2; exit 1; }
# compose <project> <args...>: the launch stack's compose files and test values under another project name.
compose() {
  _p=$1
  shift
  docker compose -p "$_p" -f deploy/prod/compose.prod.yml -f deploy/e2e/compose.e2e.yml \
    --env-file deploy/e2e/e2e.env "$@"
}

work=$(mktemp -d)
cleanup() {
  rc=$?
  docker rm -f "$s3" >/dev/null 2>&1 || true
  if [ "${KEEP_DRILL:-0}" != 1 ]; then compose "$drill" down -v --remove-orphans >/dev/null 2>&1 || true; fi
  # The fetched files belong to the backup user (uid 10001): removed from inside a container.
  [ -z "${image:-}" ] || docker run --rm --user 0 -v "$work:/w" "$image" sh -c 'rm -rf /w/*' >/dev/null 2>&1 || true
  rm -rf "$work"
  exit "$rc"
}
trap cleanup EXIT
trap 'exit 130' INT TERM

[ -n "$(compose "$stack" ps --status running -q postgres)" ] ||
  die "the stack $stack is not running (deploy/e2e/stack.sh up, or set E2E_PROJECT)"
net="${stack}_default"

image="${BACKUP_IMAGE:-}"
if [ -z "$image" ]; then
  image=efz-backup:drill
  log "building the backup image from deploy/backup"
  docker build -q -t "$image" deploy/backup >/dev/null
fi

log "starting the fake S3 target on $net"
docker run -d --name "$s3" --network "$net" -v "$PWD/deploy/backup/test/fake-s3.mjs:/f/fake-s3.mjs:ro" \
  node:22.12.0-alpine node /f/fake-s3.mjs --host 0.0.0.0 --port 9090 --root /tmp/s3 >/dev/null
i=0
until docker logs "$s3" 2>/dev/null | grep -q '^listening'; do
  i=$((i + 1))
  [ "$i" -le 60 ] || die "the fake S3 target did not start within 30 s"
  sleep 0.5
done

mkdir -p "$work/status" "$work/restore"
chmod 777 "$work/status" "$work/restore"

# --- 1. Backup of the running stack ---
t0=$(date +%s)
log "backup.sh against $stack"
# shellcheck disable=SC2086
docker run --rm --network "$net" -e PGHOST=postgres -e PGUSER=platform -e PGDATABASE=platform \
  -e PGPASSWORD="$pg_password" $s3_env -v "${stack}_uploads:/data/uploads:ro" -v "${stack}_keys:/keys:ro" \
  -v "$work/status:/status" "$image" backup.sh
t1=$(date +%s)

# --- 2. Restore into a new project with empty volumes ---
log "fetch.sh latest"
# shellcheck disable=SC2086
docker run --rm --network "$net" $s3_env -e BACKUP_RESTORE_DIR=/restore -v "$work/restore:/restore" "$image" \
  fetch.sh latest
compose "$drill" down -v --remove-orphans >/dev/null 2>&1 || true
for v in uploads keys; do
  docker volume create --label com.docker.compose.project="$drill" --label com.docker.compose.volume="$v" \
    "${drill}_$v" >/dev/null
done
log "untarring the uploads and the signing keys into ${drill}_uploads and ${drill}_keys"
docker run --rm --user 0 -v "${drill}_uploads:/data/uploads" -v "${drill}_keys:/keys" -v "$work/restore:/restore:ro" \
  "$image" sh -c 'tar -C /data/uploads -xpf /restore/uploads.tar && tar -C /keys -xpf /restore/keys.tar &&
    chown -R 10001:10001 /data/uploads /keys'
log "starting an empty PostgreSQL in $drill"
compose "$drill" up -d --wait --no-deps postgres >/dev/null 2>&1 || die "PostgreSQL of $drill did not start"
log "pg_restore --no-owner"
db_env="-e PGHOST=postgres -e PGUSER=platform -e PGDATABASE=platform -e PGPASSWORD=$pg_password"
# shellcheck disable=SC2086
docker run --rm --network "${drill}_default" $db_env -v "$work/restore:/restore:ro" "$image" \
  pg_restore --no-owner --no-privileges --exit-on-error -d platform /restore/db.dump

# The counts before the app starts: its jobs may change rows once it runs.
# shellcheck disable=SC2086
docker run --rm --network "${drill}_default" $db_env "$image" \
  sh -c '. /backup/lib.sh && counts_sql | psql -X -qAt -F "$(printf "\t")" -v ON_ERROR_STOP=1' > "$work/restored.tsv"
counts_equal=0
tables=$(wc -l < "$work/restored.tsv" | tr -d ' ')
if diff "$work/restore/counts.tsv" "$work/restored.tsv" > "$work/diff.txt"; then
  counts_equal=1
  log "row counts equal counts.tsv ($tables tables)"
else
  log "row counts differ (< backup, > restored):"
  cat "$work/diff.txt"
fi

log "starting the app on the restored data"
compose "$drill" up -d --wait --no-deps app >/dev/null 2>&1 || die "the restored app did not become healthy"
compose "$drill" exec -T app curl -fsS localhost:8080/readyz >/dev/null || die "the restored app is not ready"
t2=$(date +%s)

log "backup: $((t1 - t0)) s; restore (fetch to a ready app): $((t2 - t1)) s; total: $((t2 - t0)) s"
[ "$counts_equal" = 1 ] || die "the restored row counts differ from counts.tsv"
log "restore drill passed: $tables tables equal, the app ready on the restored data"
