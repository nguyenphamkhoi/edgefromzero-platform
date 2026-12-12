#!/bin/sh
# Upload test of the backup library against fake-s3.mjs (OPS-11): needs node, curl and openssl, no Docker.
#   sh deploy/backup/test/upload-test.sh
# Checks: encrypt -> put -> list -> get -> decrypt equals the original, copy, retention over planted dates deletes exactly
# the expired objects, a wrong passphrase fails, a wrong access key is refused, backup.sh --dry-run changes nothing.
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

export R2_ENDPOINT="http://127.0.0.1:$port" R2_ACCESS_KEY_ID=test-key R2_SECRET_ACCESS_KEY=test-secret
export R2_BUCKET=test-bucket BACKUP_PASSPHRASE=correct-passphrase

# 1. encrypt -> put -> list -> get -> decrypt
head -c 200000 /dev/urandom > "$tmp/plain"
encrypt "$tmp/plain" "$tmp/plain.enc"
s3_put "$tmp/plain.enc" daily/2026-12-07/db.dump.enc
check "list shows the object" "$([ "$(s3_list daily/2026-12-07/)" = daily/2026-12-07/db.dump.enc ] && echo 0 || echo 1)"
s3_get daily/2026-12-07/db.dump.enc "$tmp/got.enc"
decrypt "$tmp/got.enc" "$tmp/got"
check "round trip equals the original" "$(cmp -s "$tmp/plain" "$tmp/got" && echo 0 || echo 1)"
check "the stored object is not the plaintext" "$(cmp -s "$tmp/plain" "$tmp/got.enc" && echo 1 || echo 0)"

# 2. copy
s3_copy daily/2026-12-07/db.dump.enc monthly/2026-12/db.dump.enc
s3_get monthly/2026-12/db.dump.enc "$tmp/copy.enc"
check "copy has the same bytes" "$(cmp -s "$tmp/got.enc" "$tmp/copy.enc" && echo 0 || echo 1)"

# 3. wrong passphrase
if BACKUP_PASSPHRASE=wrong decrypt "$tmp/got.enc" "$tmp/bad" 2>/dev/null && cmp -s "$tmp/plain" "$tmp/bad"; then rc=1; else rc=0; fi
check "wrong passphrase does not give the original" "$rc"

# 4. a wrong access key is refused
if (R2_ACCESS_KEY_ID=other-key s3_list daily/ >/dev/null 2>&1); then rc=1; else rc=0; fi
check "wrong access key is refused" "$rc"

# 5. retention over planted dates (today = 2026-12-07: daily cutoff 2026-11-23, monthly cutoff 2026-06)
export BACKUP_TODAY=2026-12-07
: > "$tmp/empty"
for k in daily/2026-11-22/x daily/2026-11-23/x daily/2026-12-06/x monthly/2026-05/x monthly/2026-06/x monthly/2026-11/x; do
  s3_put "$tmp/empty" "$k"
done
retention_apply 1 > "$tmp/dry.out"
check "dry-run retention deletes nothing" "$([ "$(s3_list daily/2026-11-22/)" = daily/2026-11-22/x ] && echo 0 || echo 1)"
retention_apply 0 > /dev/null
left=$(s3_list "" | tr '\n' ' ')
want="daily/2026-11-23/x daily/2026-12-06/x daily/2026-12-07/db.dump.enc monthly/2026-06/x monthly/2026-11/x monthly/2026-12/db.dump.enc "
check "retention deleted exactly the expired objects" "$([ "$left" = "$want" ] && echo 0 || { echo "  left: $left"; echo 1; })"
check "daily_cutoff crosses a year" "$([ "$(BACKUP_TODAY=2027-01-05 daily_cutoff 14)" = 2026-12-22 ] && echo 0 || echo 1)"
check "monthly_cutoff crosses a year" "$([ "$(BACKUP_TODAY=2027-03-01 monthly_cutoff 6)" = 2026-09 ] && echo 0 || echo 1)"

# 6. backup.sh --dry-run against the fake target changes nothing, and a missing variable is named
before=$(cd "$tmp/s3" && find . -type f | sort | tr '\n' ' ')
sh "$here/../backup.sh" --dry-run > "$tmp/dry-run.out"
after=$(cd "$tmp/s3" && find . -type f | sort | tr '\n' ' ')
check "backup.sh --dry-run writes and deletes nothing" "$([ "$before" = "$after" ] && echo 0 || echo 1)"
check "backup.sh --dry-run lists the objects it would write" "$(grep -q 'would write daily/2026-12-07/counts.tsv' "$tmp/dry-run.out" && echo 0 || echo 1)"
unset_out=$(env -u R2_BUCKET sh "$here/../backup.sh" --dry-run 2>&1 || true)
check "a missing variable is named" "$(echo "$unset_out" | grep -q 'missing configuration: R2_BUCKET' && echo 0 || echo 1)"
check "the passphrase never reaches the output" "$(grep -q correct-passphrase "$tmp/dry-run.out" && echo 1 || echo 0)"

[ "$fails" = 0 ] && echo "upload-test: all checks passed" || { echo "upload-test: $fails check(s) failed"; exit 1; }
