#!/bin/sh
# Status-line test of restore-test.sh against fake-s3.mjs (ADM-03, OPS-11): needs node, curl and openssl, no Docker.
#   sh deploy/backup/test/restore-status-test.sh
# The PostgreSQL tools (initdb, pg_ctl, createdb, pg_restore, psql) and the report mail are stubs on PATH; the download
# and decryption are the real fetch.sh. Checks: one "<UTC ISO time> restore <ok|failed> <detail>" line in
# RESTORE_STATUS_FILE after a pass, a count mismatch, a failed mail, a wrong passphrase, an empty bucket, a missing variable
# and a refused listing; an unwritable status file only warns; no secret reaches the line.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
. "$here/../lib.sh"

tmp=$(mktemp -d)
server_pid=""
stop() { [ -z "$server_pid" ] || kill "$server_pid" 2>/dev/null || true; rm -rf "$tmp"; }
trap stop EXIT
trap 'exit 130' INT TERM

fails=0
check() { # <name> <exit status of the check: 0 = ok>
  if [ "$2" = 0 ]; then echo "ok   $1"; else echo "FAIL $1"; fails=$((fails + 1)); fi
}

FAKE_S3_ACCESS_KEY=test-key node "$here/fake-s3.mjs" --root "$tmp/s3" > "$tmp/server.out" &
server_pid=$!
i=0
# Up to 30 s: node can take more than 10 s to start on a loaded Windows machine.
while ! grep -q '^listening' "$tmp/server.out" 2>/dev/null; do
  i=$((i + 1)); [ "$i" -le 300 ] || { echo "fake-s3.mjs did not start within 30 s" >&2; exit 1; }
  sleep 0.1
done
port=$(awk '{print $2}' "$tmp/server.out")

# Stubs: the PostgreSQL tools succeed; psql prints FAKE_PSQL_OUT; curl to smtp(s):// exits FAKE_MAIL_RC, any other
# curl is the real one.
mkdir -p "$tmp/bin"
for t in initdb pg_ctl createdb pg_restore; do printf '#!/bin/sh\nexit 0\n' > "$tmp/bin/$t"; done
printf '#!/bin/sh\ncat > /dev/null\ncat "$FAKE_PSQL_OUT"\n' > "$tmp/bin/psql"
cat > "$tmp/bin/curl" <<EOF
#!/bin/sh
for a in "\$@"; do
  case "\$a" in smtp://*|smtps://*) cat > /dev/null; exit "\${FAKE_MAIL_RC:-0}" ;; esac
done
exec "$(command -v curl)" "\$@"
EOF
chmod 755 "$tmp"/bin/*
export PATH="$tmp/bin:$PATH"

export R2_ENDPOINT="http://127.0.0.1:$port" R2_ACCESS_KEY_ID=test-key R2_SECRET_ACCESS_KEY=test-secret
export R2_BUCKET=test-bucket BACKUP_PASSPHRASE=correct-passphrase
export BACKUP_REPORT_EMAIL=owner@example.test MAIL_HOST=mail.example.test MAIL_PORT=1025
export RESTORE_STATUS_FILE="$tmp/restore-status"

# One day of backup: two tables in counts.tsv, encrypted placeholder objects.
printf 'content.posts\t3\nidentity.users\t5\n' > "$tmp/counts.tsv"
s3_put "$tmp/counts.tsv" daily/2026-12-07/counts.tsv
head -c 1000 /dev/urandom > "$tmp/blob"
encrypt "$tmp/blob" "$tmp/blob.enc"
for o in db.dump uploads.tar keys.tar; do s3_put "$tmp/blob.enc" "daily/2026-12-07/$o.enc"; done
printf 'content.posts\t3\nidentity.users\t4\n' > "$tmp/counts-differ.tsv"

# run <name> [VAR=value ...]: restore-test.sh with a fresh status file; its exit status goes to $tmp/<name>.rc.
run() {
  _name=$1; shift
  rm -f "$RESTORE_STATUS_FILE"
  rc=0
  env FAKE_PSQL_OUT="$tmp/counts.tsv" "$@" sh "$here/../restore-test.sh" > "$tmp/$_name.out" 2> "$tmp/$_name.err" || rc=$?
  echo "$rc" > "$tmp/$_name.rc"
}
line_is() { # <expected "restore <ok|failed> <detail>">: exactly one line, a UTC ISO time, then the expected text
  [ -f "$RESTORE_STATUS_FILE" ] && [ "$(wc -l < "$RESTORE_STATUS_FILE" | tr -d ' ')" = 1 ] &&
    grep -Eq '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z ' "$RESTORE_STATUS_FILE" &&
    [ "$(cut -d' ' -f2- "$RESTORE_STATUS_FILE")" = "$1" ] && echo 0 ||
    { echo "  status: $(cat "$RESTORE_STATUS_FILE" 2>/dev/null || echo '<none>')" >&2; echo 1; }
}
rc_is() { [ "$(cat "$tmp/$1.rc")" = "$2" ] && echo 0 || { echo "  exit: $(cat "$tmp/$1.rc")" >&2; echo 1; }; }

# 1. a pass writes an ok line
run pass
check "a pass exits 0" "$(rc_is pass 0)"
check "a pass writes 'restore ok' with the day and the table count" "$(line_is 'restore ok daily/2026-12-07 tables=2')"
check "no secret reaches the status line" \
  "$(grep -Eq 'correct-passphrase|test-secret|test-key|owner@example|mail\.example' "$RESTORE_STATUS_FILE" && echo 1 || echo 0)"

# 2. different row counts
run differ FAKE_PSQL_OUT="$tmp/counts-differ.tsv"
check "a count mismatch exits non-zero" "$(rc_is differ 1)"
check "a count mismatch writes 'restore failed'" "$(line_is 'restore failed daily/2026-12-07 row counts differ')"

# 3. the report mail fails
run mail FAKE_MAIL_RC=1
check "a failed report mail exits non-zero" "$(rc_is mail 1)"
check "a failed report mail writes 'restore failed'" \
  "$(line_is 'restore failed daily/2026-12-07 tables=2; report mail not sent')"

# 4. a wrong passphrase
run passphrase BACKUP_PASSPHRASE=wrong-passphrase
check "a wrong passphrase writes 'restore failed'" \
  "$(line_is 'restore failed daily/2026-12-07 download or decryption failed')"

# 5. an empty bucket
run empty R2_BUCKET=empty-bucket
check "an empty bucket writes 'restore failed no backup found'" "$(line_is 'restore failed no backup found')"

# 6. early failures go through the trap
run config BACKUP_REPORT_EMAIL=
check "a missing variable exits 2" "$(rc_is config 2)"
check "a missing variable writes a failed line" \
  "$(line_is 'restore failed stopped at the configuration check (exit 2)')"
run listing R2_ACCESS_KEY_ID=other-key
check "a refused listing writes a failed line" \
  "$(line_is 'restore failed stopped at the listing of the backups (exit 1)')"

# 7. an unwritable status file only warns
run unwritable RESTORE_STATUS_FILE="$tmp/no-such-dir/restore-status"
check "an unwritable status file does not change the result" "$(rc_is unwritable 0)"
check "an unwritable status file warns" "$(grep -q 'WARN: cannot write' "$tmp/unwritable.err" && echo 0 || echo 1)"

# 8. a usage error is not a run: no line
rm -f "$RESTORE_STATUS_FILE"
rc=0; sh "$here/../restore-test.sh" --bad > /dev/null 2>&1 || rc=$?
check "a usage error exits 2 and writes no line" "$([ "$rc" = 2 ] && [ ! -e "$RESTORE_STATUS_FILE" ] && echo 0 || echo 1)"

[ "$fails" = 0 ] && echo "restore-status-test: all checks passed" || { echo "restore-status-test: $fails check(s) failed"; exit 1; }
