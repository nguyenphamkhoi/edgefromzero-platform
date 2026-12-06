#!/bin/sh
# Downloads and decrypts one day of backup into /restore (DEPLOYMENT.md §9, restore after losing the VPS).
#   fetch.sh latest|<yyyy-MM-dd>
# Writes db.dump, uploads.tar, keys.tar and counts.tsv into BACKUP_RESTORE_DIR (/restore).
set -eu
. "$(dirname "$0")/lib.sh"

[ $# -eq 1 ] || { echo "Usage: fetch.sh latest|<yyyy-MM-dd>" >&2; exit 2; }
s3_config_check
out="${BACKUP_RESTORE_DIR:-/restore}"
day="$1"
if [ "$day" = latest ]; then
  day=$(latest_day)
  [ -n "$day" ] || die "no backup found under daily/"
fi
case "$day" in
  [0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]) ;;
  *) echo "Usage: fetch.sh latest|<yyyy-MM-dd>" >&2; exit 2 ;;
esac

mkdir -p "$out"
log "fetching daily/$day into $out"
s3_get "daily/$day/counts.tsv" "$out/counts.tsv"
for o in db.dump uploads.tar keys.tar; do
  s3_get "daily/$day/$o.enc" "$out/$o.enc"
  decrypt "$out/$o.enc" "$out/$o" || { rm -f "$out/$o.enc" "$out/$o"; die "cannot decrypt $o (wrong BACKUP_PASSPHRASE?)"; }
  rm -f "$out/$o.enc"
done
log "done: $out/db.dump, uploads.tar, keys.tar, counts.tsv"
