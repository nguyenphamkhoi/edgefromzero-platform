#!/bin/sh
# Nightly backup (OPS-11, ADR 0018): database, uploads and signing keys, encrypted, to R2 (or the fake S3 target).
#   backup.sh [--dry-run]
# Variables: lib.sh; PGHOST (postgres), PGUSER (platform), PGDATABASE (platform), PGPASSWORD; BACKUP_UPLOADS_DIR
# (/data/uploads), BACKUP_KEYS_DIR (/keys), BACKUP_STATUS_FILE (/status/backup-status).
set -eu
. "$(dirname "$0")/lib.sh"

dry=0
case "${1:-}" in
  "") ;;
  --dry-run) dry=1 ;;
  *) echo "Usage: backup.sh [--dry-run]" >&2; exit 2 ;;
esac

export PGHOST="${PGHOST:-postgres}" PGUSER="${PGUSER:-platform}" PGDATABASE="${PGDATABASE:-platform}"
uploads_dir="${BACKUP_UPLOADS_DIR:-/data/uploads}"
keys_dir="${BACKUP_KEYS_DIR:-/keys}"
status_file="${BACKUP_STATUS_FILE:-/status/backup-status}"

s3_config_check
day=$(today)
month=${day%-*}
objects="db.dump.enc uploads.tar.enc keys.tar.enc counts.tsv"

if [ "$dry" = 1 ]; then
  log "dry run: configuration ok (endpoint, bucket, keys and passphrase are set)"
  log "daily/ now: $(s3_list daily/ | awk -F/ '{print $2}' | sort -u | tr '\n' ' ')"
  log "monthly/ now: $(s3_list monthly/ | awk -F/ '{print $2}' | sort -u | tr '\n' ' ')"
  for o in $objects; do log "would write daily/$day/$o"; done
  if [ -z "$(s3_list "monthly/$month/")" ]; then
    for o in $objects; do log "would copy daily/$day/$o to monthly/$month/$o"; done
  else
    log "monthly/$month/ exists: no monthly copy"
  fi
  retention_apply 1
  log "dry run finished: no dump, no tar, nothing written or deleted"
  exit 0
fi

config_check PGPASSWORD
work=$(mktemp -d)
snap_pid=""
result="failed"
sizes=""

write_status() {
  printf '%s backup %s daily/%s %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$result" "$day" "$sizes" > "$status_file" ||
    echo "WARN: cannot write $status_file" >&2
}
cleanup() {
  rc=$?
  exec 3>&- 2>/dev/null || true
  [ -z "$snap_pid" ] || kill "$snap_pid" 2>/dev/null || true
  rm -rf "$work" # the plaintext dump and tars exist only in this folder
  if [ "$rc" -ne 0 ]; then result="failed"; write_status; fi
  exit "$rc"
}
trap cleanup EXIT
trap 'exit 130' INT TERM

# One exported snapshot: the counts and the dump see the same state of the database.
mkfifo "$work/in"
psql -X -qAt -v ON_ERROR_STOP=1 < "$work/in" > "$work/snap" &
snap_pid=$!
exec 3> "$work/in"
printf 'BEGIN ISOLATION LEVEL REPEATABLE READ;\nSELECT pg_export_snapshot();\n' >&3
i=0
while [ ! -s "$work/snap" ]; do
  i=$((i + 1)); [ "$i" -le 100 ] || die "no snapshot from the database"
  kill -0 "$snap_pid" 2>/dev/null || die "cannot connect to the database"
  sleep 0.1 2>/dev/null || sleep 1
done
snapshot=$(head -n 1 "$work/snap")

{
  printf 'BEGIN ISOLATION LEVEL REPEATABLE READ;\nSET TRANSACTION SNAPSHOT '"'"'%s'"'"';\n' "$snapshot"
  counts_sql
  printf 'COMMIT;\n'
} | psql -X -qAt -F "$(printf '\t')" -v ON_ERROR_STOP=1 > "$work/counts.tsv"
pg_dump -Fc --snapshot="$snapshot" -f "$work/db.dump"
printf 'ROLLBACK;\n' >&3
exec 3>&-
wait "$snap_pid" || true
snap_pid=""

tar -C "$uploads_dir" -cf "$work/uploads.tar" .
tar -C "$keys_dir" -cf "$work/keys.tar" .
encrypt "$work/db.dump" "$work/db.dump.enc"
encrypt "$work/uploads.tar" "$work/uploads.tar.enc"
encrypt "$work/keys.tar" "$work/keys.tar.enc"
rm -f "$work/db.dump" "$work/uploads.tar" "$work/keys.tar"

for o in $objects; do
  s3_put "$work/$o" "daily/$day/$o"
  log "uploaded daily/$day/$o"
done
sizes="db=$(wc -c < "$work/db.dump.enc" | tr -d ' ') uploads=$(wc -c < "$work/uploads.tar.enc" | tr -d ' ') keys=$(wc -c < "$work/keys.tar.enc" | tr -d ' ')"

if [ -z "$(s3_list "monthly/$month/")" ]; then
  for o in $objects; do s3_copy "daily/$day/$o" "monthly/$month/$o"; done
  log "copied the day to monthly/$month/"
fi

retention_apply 0
result="ok"
write_status
log "backup finished: $sizes"
