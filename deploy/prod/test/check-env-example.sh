#!/bin/sh
# Fails when a ${VAR} of a compose file is missing from deploy/prod/.env.example, when .env.example lists a variable no
# compose file uses, or when a value is not empty (OPS-08). Run from anywhere: sh deploy/prod/test/check-env-example.sh
set -eu

root="$(cd "$(dirname "$0")/../../.." && pwd)"
example="$root/deploy/prod/.env.example"

used="$(mktemp)"
listed="$(mktemp)"
trap 'rm -f "$used" "$listed"' EXIT

# One file per iteration, so a path with spaces stays whole.
for f in "$root/deploy/prod/compose.prod.yml" "$root"/deploy/backup/compose*.yml; do
  [ -f "$f" ] && grep -ho '\${[A-Za-z_][A-Za-z0-9_]*' "$f"
done | sed 's/^\${//' | sort -u >"$used"
grep -E '^[A-Za-z_][A-Za-z0-9_]*=' "$example" | cut -d= -f1 | sort -u >"$listed"

status=0
for v in $(comm -23 "$used" "$listed"); do
  echo "check-env-example: $v is used by a compose file but missing from .env.example" >&2
  status=1
done
for v in $(comm -13 "$used" "$listed"); do
  echo "check-env-example: $v is in .env.example but no compose file uses it" >&2
  status=1
done
if grep -E '^[A-Za-z_][A-Za-z0-9_]*=.' "$example" >/dev/null; then
  echo "check-env-example: .env.example must hold no value (every line is NAME=)" >&2
  status=1
fi
[ "$status" -eq 0 ] && echo "check-env-example: $(wc -l <"$used" | tr -d ' ') variables, all listed, none with a value"
exit "$status"
