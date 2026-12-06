# Shared functions of the backup scripts (OPS-11). POSIX sh, sourced: . /backup/lib.sh. Never prints a secret.
# Variables: R2_ENDPOINT, R2_ACCESS_KEY_ID, R2_SECRET_ACCESS_KEY, R2_BUCKET, BACKUP_PASSPHRASE.

log() { printf '%s %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$*"; }
die() { log "ERROR: $*" >&2; exit 1; }

# Stops with the name of the first missing variable (never its value).
config_check() {
  for _v in "$@"; do
    eval "_val=\${$_v:-}"
    [ -n "$_val" ] || { log "ERROR: missing configuration: $_v" >&2; exit 2; }
  done
  [ -z "${R2_ENDPOINT:-}" ] || R2_ENDPOINT="${R2_ENDPOINT%/}"
}
s3_config_check() { config_check R2_ENDPOINT R2_ACCESS_KEY_ID R2_SECRET_ACCESS_KEY R2_BUCKET BACKUP_PASSPHRASE; }

# encrypt <in> <out> / decrypt <in> <out>: the passphrase comes from the environment, never from the command line.
encrypt() { openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -pass env:BACKUP_PASSPHRASE -in "$1" -out "$2"; }
decrypt() { openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -pass env:BACKUP_PASSPHRASE -in "$1" -out "$2"; }

sha256_file() { openssl dgst -sha256 -hex "$1" | awk '{print $NF}'; }
EMPTY_SHA256=e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855

s3_url() { printf '%s/%s/%s' "$R2_ENDPOINT" "$R2_BUCKET" "$1"; }

# s3_curl <url> <curl arguments>: signed request; the credentials go through a config on stdin, not through the arguments.
s3_curl() {
  _url="$1"; shift
  printf 'user = "%s:%s"\n' "$R2_ACCESS_KEY_ID" "$R2_SECRET_ACCESS_KEY" |
    curl -sS --fail --max-time 900 -K - --aws-sigv4 "aws:amz:auto:s3" "$@" "$_url"
}

s3_put() { # <file> <key>
  s3_curl "$(s3_url "$2")" -H "x-amz-content-sha256: $(sha256_file "$1")" -T "$1" -o /dev/null
}
s3_get() { # <key> <file>
  s3_curl "$(s3_url "$1")" -H "x-amz-content-sha256: $EMPTY_SHA256" -o "$2"
}
s3_copy() { # <source key> <destination key>
  s3_curl "$(s3_url "$2")" -X PUT -H "x-amz-content-sha256: $EMPTY_SHA256" \
    -H "x-amz-copy-source: /$R2_BUCKET/$1" -o /dev/null
}
s3_delete() { # <key>
  s3_curl "$(s3_url "$1")" -X DELETE -H "x-amz-content-sha256: $EMPTY_SHA256" -o /dev/null
}
# s3_list <prefix>: the keys, one per line (one page of at most 1000, far above 14 + 6 days of four objects).
s3_list() {
  _enc=$(printf '%s' "$1" | sed 's#/#%2F#g')
  _xml=$(s3_curl "$R2_ENDPOINT/$R2_BUCKET?list-type=2&prefix=$_enc" -H "x-amz-content-sha256: $EMPTY_SHA256") || return 1
  printf '%s\n' "$_xml" | grep -o '<Key>[^<]*</Key>' | sed 's#<Key>##; s#</Key>##' || true
}

# --- calendar arithmetic without GNU date (BusyBox and macOS differ): days since 1970-01-01 <-> y m d ---
days_from_civil() { # <y> <m> <d> -> days
  _y=$1; _m=${2#0}; _d=${3#0}
  [ "$_m" -gt 2 ] || _y=$((_y - 1))
  _era=$((_y / 400)); _yoe=$((_y - _era * 400))
  if [ "$_m" -gt 2 ]; then _mp=$((_m - 3)); else _mp=$((_m + 9)); fi
  _doy=$(((153 * _mp + 2) / 5 + _d - 1))
  _doe=$((_yoe * 365 + _yoe / 4 - _yoe / 100 + _doy))
  echo $((_era * 146097 + _doe - 719468))
}
civil_from_days() { # <days> -> yyyy-MM-dd
  _z=$(($1 + 719468)); _era=$((_z / 146097)); _doe=$((_z - _era * 146097))
  _yoe=$(((_doe - _doe / 1460 + _doe / 36524 - _doe / 146096) / 365))
  _y=$((_yoe + _era * 400)); _doy=$((_doe - (365 * _yoe + _yoe / 4 - _yoe / 100)))
  _mp=$(((5 * _doy + 2) / 153)); _d=$((_doy - (153 * _mp + 2) / 5 + 1))
  if [ "$_mp" -lt 10 ]; then _m=$((_mp + 3)); else _m=$((_mp - 9)); fi
  [ "$_m" -gt 2 ] || _y=$((_y + 1))
  printf '%04d-%02d-%02d\n' "$_y" "$_m" "$_d"
}
# BACKUP_TODAY (yyyy-MM-dd) replaces the clock, for the tests.
today() { echo "${BACKUP_TODAY:-$(date -u +%Y-%m-%d)}"; }
daily_cutoff() { # <days> -> the date that many days before today
  _t=$(today)
  civil_from_days $(($(days_from_civil "${_t%%-*}" "$(echo "$_t" | cut -d- -f2)" "$(echo "$_t" | cut -d- -f3)") - $1))
}
monthly_cutoff() { # <months> -> yyyy-MM, that many months before this one
  _t=$(today); _y=${_t%%-*}; _m=$(echo "$_t" | cut -d- -f2); _m=${_m#0}
  _n=$((_y * 12 + _m - 1 - $1))
  printf '%04d-%02d\n' $((_n / 12)) $((_n % 12 + 1))
}
# expired_keys <prefix> <cutoff>: keys under <prefix> (daily/ or monthly/) whose date segment sorts before <cutoff>.
expired_keys() {
  s3_list "$1" | awk -F/ -v c="$2" '$2 < c'
}
# retention_apply <dry-run: 0|1>: lists (dry run) or deletes the expired daily (14 days) and monthly (6 months) objects.
retention_apply() {
  _dry=$1; _n=0
  _dk=$(expired_keys daily/ "$(daily_cutoff 14)") || return 1
  _mk=$(expired_keys monthly/ "$(monthly_cutoff 6)") || return 1
  for _k in $_dk $_mk; do
    if [ "$_dry" = 1 ]; then log "would delete $_k"; else s3_delete "$_k"; log "deleted $_k"; fi
    _n=$((_n + 1))
  done
  log "retention: $_n expired object(s)"
}
latest_day() { # -> the newest yyyy-MM-dd under daily/
  s3_list daily/ | awk -F/ '{print $2}' | sort -u | tail -n 1
}

# Row count of every table of the six schemas: "<schema>.<table><TAB><count>".
counts_sql() {
  cat <<'SQL'
SELECT table_schema || '.' || table_name,
       (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM %I.%I', table_schema, table_name), false, true, '')))[1]::text
  FROM information_schema.tables
 WHERE table_type = 'BASE TABLE'
   AND table_schema IN ('identity', 'content', 'forum', 'journal', 'notification', 'admin')
 ORDER BY 1;
SQL
}
