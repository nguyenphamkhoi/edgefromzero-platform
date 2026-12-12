#!/bin/sh
# Launch check (MIG-05, Phase 4 decision 18): the security headers, the hidden management endpoints, the login attempt
# limit and the privacy page of a running stack, through Caddy, with curl.
#   check-launch.sh <base> [--insecure] [--privacy-warn-only] [--expect-indexing]
#     <base>               https://localhost, https://beta.edgefromzero.dev, ...
#     --insecure           accept a self-signed certificate (the local and CI stacks)
#     --privacy-warn-only  the CMS-18 placeholder on /privacy/ is a warning, not a failure (the CI job, until W15)
#     --expect-indexing    after the cut-over (SITE_BETA=false): no X-Robots-Tag on the pages
# Read-only except six failed logins of a new unknown address (example.invalid). They also count against the login
# limit of this machine's address (5 failures in 15 minutes), so a login from here may answer 429 for up to 15 minutes.
# The expected Content-Security-Policy is read from the Caddyfile next to this folder (CADDYFILE overrides the path).
# Exit: 0 every check passed (warnings allowed), 1 a check failed, 2 usage.
set -eu

usage() {
  echo "Usage: check-launch.sh <base> [--insecure] [--privacy-warn-only] [--expect-indexing]" >&2
  exit 2
}

[ $# -ge 1 ] || usage
base="${1%/}"
shift
case "$base" in
  http://* | https://*) ;;
  *) usage ;;
esac
insecure=""
privacy_warn=0
expect_indexing=0
for arg in "$@"; do
  case "$arg" in
    --insecure) insecure="-k" ;;
    --privacy-warn-only) privacy_warn=1 ;;
    --expect-indexing) expect_indexing=1 ;;
    *) usage ;;
  esac
done

caddyfile="${CADDYFILE:-$(dirname "$0")/../Caddyfile}"
[ -f "$caddyfile" ] || { echo "check-launch.sh: no Caddyfile at $caddyfile (set CADDYFILE)" >&2; exit 2; }
expected_csp=$(sed -n 's/^[[:space:]]*Content-Security-Policy "\(.*\)"[[:space:]]*$/\1/p' "$caddyfile" | head -n 1)
[ -n "$expected_csp" ] || { echo "check-launch.sh: no Content-Security-Policy line in $caddyfile" >&2; exit 2; }

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failures=0
warnings=0
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*"; failures=$((failures + 1)); }
warn() { echo "WARN  $*"; warnings=$((warnings + 1)); }

# fetch <name> <path> [curl arguments...]: headers into $work/<name>.h, body into $work/<name>.b; prints the status.
fetch() {
  _name=$1 _path=$2
  shift 2
  curl -sS $insecure --max-time 20 -D "$work/$_name.h" -o "$work/$_name.b" -w '%{http_code}' "$@" "$base$_path" ||
    echo 000
}
# header <name> <field>: the value of the first such header (case-insensitive name), without the line end.
header() {
  awk -v f="$(echo "$2" | tr 'A-Z' 'a-z')" 'BEGIN { FS = ":" } {
    n = tolower($1); sub(/\r$/, "")
    if (n == f) { v = substr($0, length($1) + 2); sub(/^[ \t]+/, "", v); print v; exit }
  }' "$work/$1.h"
}

echo "Launch check of $base"

# 1. Security headers on a page the app answers (/, head tags) and on one the file server answers (/login).
for page in / /login; do
  name=page$(echo "$page" | tr -c 'a-z' '_')
  status=$(fetch "$name" "$page" -H 'Accept: text/html')
  [ "$status" = 200 ] || { fail "$page answers $status, expected 200"; continue; }
  hsts=$(header "$name" Strict-Transport-Security)
  case "$hsts" in
    *max-age=*) ok "$page Strict-Transport-Security: $hsts" ;;
    *) fail "$page Strict-Transport-Security missing" ;;
  esac
  [ "$(header "$name" X-Content-Type-Options)" = nosniff ] && ok "$page X-Content-Type-Options: nosniff" ||
    fail "$page X-Content-Type-Options is not nosniff"
  referrer=$(header "$name" Referrer-Policy)
  [ -n "$referrer" ] && ok "$page Referrer-Policy: $referrer" || fail "$page Referrer-Policy missing"
  csp=$(header "$name" Content-Security-Policy)
  if [ "$csp" = "$expected_csp" ]; then
    ok "$page Content-Security-Policy equals the Caddyfile's"
  else
    fail "$page Content-Security-Policy differs from the Caddyfile's: '${csp:-<none>}'"
  fi
  server=$(header "$name" Server)
  [ -z "$server" ] && ok "$page no Server header" || fail "$page sends Server: $server"
  robots=$(header "$name" X-Robots-Tag)
  if [ "$expect_indexing" = 1 ]; then
    [ -z "$robots" ] && ok "$page no X-Robots-Tag (indexing allowed)" || fail "$page sends X-Robots-Tag: $robots"
  else
    case "$robots" in
      *noindex*) ok "$page X-Robots-Tag: $robots (beta)" ;;
      *) fail "$page X-Robots-Tag missing while beta (run with --expect-indexing after the cut-over)" ;;
    esac
  fi
done

# 2. The draft preview page is never indexed (CMS-15).
status=$(fetch preview /preview -H 'Accept: text/html')
case "$(header preview X-Robots-Tag)" in
  *noindex*) ok "/preview X-Robots-Tag: $(header preview X-Robots-Tag)" ;;
  *) fail "/preview has no X-Robots-Tag: noindex (status $status)" ;;
esac

# 3. Management endpoints are not served by the app through Caddy (the SPA shell or an error instead).
for path in /actuator/health /actuator /v3/api-docs; do
  status=$(fetch mgmt "$path" -H 'Accept: application/json')
  if grep -Eq '"status" *: *"(UP|DOWN|OUT_OF_SERVICE)"|"_links"|"openapi" *:' "$work/mgmt.b"; then
    fail "$path is served by the app (status $status)"
  else
    ok "$path not served by the app (status $status)"
  fi
done

# 4. Failed logins of an unknown address past the budget answer 429 with Retry-After.
email="launch-check-$(date +%s)-$$@example.invalid"
limited=""
i=0
while [ "$i" -lt 8 ]; do
  i=$((i + 1))
  status=$(fetch login /api/v1/auth/login -X POST -H 'Content-Type: application/json' \
    --data "{\"email\":\"$email\",\"password\":\"not-the-password-$i\"}")
  if [ "$status" = 429 ]; then
    limited=$i
    break
  fi
  case "$status" in
    400 | 401) ;;
    *) fail "failed login $i answered $status, expected 401"; break ;;
  esac
done
if [ -n "$limited" ]; then
  retry=$(header login Retry-After)
  case "$retry" in
    '' | *[!0-9]*) fail "failed login $limited answered 429 without a numeric Retry-After" ;;
    *) ok "failed login $limited of an unknown address answered 429 with Retry-After: $retry" ;;
  esac
else
  fail "8 failed logins of an unknown address never answered 429"
fi

# 5. The privacy page is no longer the CMS-18 placeholder (WAITING_ON_USER W15).
status=$(fetch privacy /api/v1/public/pages/privacy -H 'Accept: application/json')
if [ "$status" != 200 ]; then
  fail "/api/v1/public/pages/privacy answers $status, expected 200"
elif grep -q 'Placeholder:' "$work/privacy.b"; then
  if [ "$privacy_warn" = 1 ]; then
    warn "the privacy page is still the placeholder (W15; docs/PRIVACY_POLICY_DRAFT.md)"
  else
    fail "the privacy page is still the placeholder (W15; docs/PRIVACY_POLICY_DRAFT.md)"
  fi
else
  ok "the privacy page is written"
fi

echo "Launch check: $failures failed, $warnings warnings"
[ "$failures" -eq 0 ]
