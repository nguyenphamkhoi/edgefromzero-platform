#!/bin/sh
# Monthly restore test (OPS-11, ADR 0018): restores the latest daily dump into a throwaway PostgreSQL inside this
# container, compares the row counts with counts.tsv, mails the result and writes one status line
# "<UTC ISO time> restore <ok|failed> <detail>" to RESTORE_STATUS_FILE, read by the admin dashboard (ADM-03).
#   restore-test.sh [--keep]
# --keep leaves the restored database running (socket /tmp/restore-pg, database platform, user platform) until the
# container is stopped, for a manual copy of rows (DEPLOYMENT.md §9).
# Variables: lib.sh; BACKUP_REPORT_EMAIL; MAIL_HOST, MAIL_PORT, MAIL_USERNAME, MAIL_PASSWORD, MAIL_SSL, MAIL_FROM;
# RESTORE_STATUS_FILE (/status/restore-status).
set -eu
. "$(dirname "$0")/lib.sh"

keep=0
case "${1:-}" in
  "") ;;
  --keep) keep=1 ;;
  *) echo "Usage: restore-test.sh [--keep]" >&2; exit 2 ;;
esac
status_file="${RESTORE_STATUS_FILE:-/status/restore-status}"
work=""
pgdir=/tmp/restore-pg
started=0
stage="the configuration check"
status_written=0

# The detail holds only the day, the table count and the result: no path, host or address.
write_status() { # <ok|failed> <detail>
  status_written=1
  printf '%s restore %s %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$1" "$2" > "$status_file" ||
    echo "WARN: cannot write $status_file" >&2
}
cleanup() {
  rc=$?
  [ "$started" = 0 ] || pg_ctl -D "$pgdir/data" -m immediate stop >/dev/null 2>&1 || true
  [ -z "$work" ] || rm -rf "$work" "$pgdir"
  # An early stop (missing configuration, no listing) still leaves a failed line; --keep wrote its line before waiting.
  [ "$status_written" = 1 ] || write_status failed "stopped at $stage (exit $rc)"
  exit "$rc"
}
trap cleanup EXIT
trap 'exit 130' INT TERM

s3_config_check
config_check BACKUP_REPORT_EMAIL MAIL_HOST MAIL_PORT

work=$(mktemp -d)

send_mail() { # <subject> <body file>
  _scheme=smtp; [ "${MAIL_SSL:-false}" != true ] || _scheme=smtps
  {
    printf 'From: %s\nTo: %s\nSubject: %s\nDate: %s\nContent-Type: text/plain; charset=utf-8\n\n' \
      "${MAIL_FROM:-no-reply@edgefromzero.dev}" "$BACKUP_REPORT_EMAIL" "$1" "$(date -u '+%a, %d %b %Y %H:%M:%S +0000')"
    cat "$2"
  } > "$work/mail.txt"
  {
    [ -z "${MAIL_USERNAME:-}" ] || printf 'user = "%s:%s"\n' "$MAIL_USERNAME" "${MAIL_PASSWORD:-}"
  } | curl -sS --fail -K - --mail-from "${MAIL_FROM:-no-reply@edgefromzero.dev}" --mail-rcpt "$BACKUP_REPORT_EMAIL" \
    -T "$work/mail.txt" "$_scheme://$MAIL_HOST:$MAIL_PORT"
}

passed=0
report="$work/report.txt"
stage="the listing of the backups"
# Listed here, not with latest_day: a refused listing must fail, not read as an empty bucket (a pipeline keeps the
# status of its last command).
keys=$(s3_list daily/) || die "cannot list the backups"
day=$(printf '%s\n' "$keys" | awk -F/ 'NF > 1 {print $2}' | sort -u | tail -n 1)
if [ -z "$day" ]; then
  echo "No backup found under daily/." > "$report"
  detail="no backup found"
else
  log "restore test of daily/$day"
  stage="the restore of daily/$day"
  export BACKUP_RESTORE_DIR="$work/fetched"
  if sh "$(dirname "$0")/fetch.sh" "$day" > "$work/fetch.log" 2>&1; then
    mkdir -p "$pgdir/sock"
    initdb -D "$pgdir/data" -U platform --auth=trust >/dev/null
    pg_ctl -D "$pgdir/data" -w -l "$pgdir/pg.log" \
      -o "-c listen_addresses='' -c unix_socket_directories=$pgdir/sock -c fsync=off" start >/dev/null
    started=1
    export PGHOST="$pgdir/sock" PGUSER=platform
    createdb platform
    export PGDATABASE=platform
    if pg_restore --no-owner --no-privileges --exit-on-error -d platform "$work/fetched/db.dump" 2> "$work/restore.log"; then
      counts_sql | psql -X -qAt -F "$(printf '\t')" -v ON_ERROR_STOP=1 > "$work/restored.tsv"
      if diff "$work/fetched/counts.tsv" "$work/restored.tsv" > "$work/diff.txt"; then
        passed=1
        tables=$(wc -l < "$work/restored.tsv" | tr -d ' ')
        printf 'Restored daily/%s: %s tables, every row count equals counts.tsv.\n' "$day" "$tables" > "$report"
        detail="daily/$day tables=$tables"
      else
        { printf 'Restored daily/%s: these tables differ (< backup, > restored):\n' "$day"; cat "$work/diff.txt"; } > "$report"
        detail="daily/$day row counts differ"
      fi
    else
      { printf 'pg_restore of daily/%s failed:\n' "$day"; head -n 20 "$work/restore.log"; } > "$report"
      detail="daily/$day pg_restore failed"
    fi
  else
    { printf 'Download or decryption of daily/%s failed:\n' "$day"; tail -n 5 "$work/fetch.log"; } > "$report"
    detail="daily/$day download or decryption failed"
  fi
fi

if [ "$passed" = 1 ]; then subject="Restore test passed"; else subject="Restore test failed"; fi
cat "$report"
stage="the report mail"
send_mail "$subject" "$report" || { log "ERROR: cannot send the report mail" >&2; passed=0; detail="$detail; report mail not sent"; }
log "$subject"
if [ "$passed" = 1 ]; then write_status ok "$detail"; else write_status failed "$detail"; fi

if [ "$keep" = 1 ] && [ "$started" = 1 ]; then
  log "--keep: the restored database stays up; connect: psql -h $pgdir/sock -U platform platform. Stop the container to remove it."
  while :; do sleep 3600; done
fi
[ "$passed" = 1 ]
