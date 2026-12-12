#!/bin/sh
# Cut-over check (MIG-06, Phase 4 decision 23): what the owner runs within 15 minutes of the DNS switch
# (DEPLOYMENT.md §10), and what the local rehearsal runs (LOCAL_DEVELOPMENT.md, "Cut-over rehearsal").
#
#   sh scripts/check-cutover.sh <apex-base> <old-base> [--insecure]
#     <apex-base>  https://edgefromzero.com (the rehearsal: https://localhost); no path
#     <old-base>   the static site at its Pages address after the switch: https://<project>.pages.dev
#     --insecure   accept a self-signed certificate (the rehearsal)
#
# Checks, one line each ("ok" or "FAIL"):
#   1. the URL comparison: scripts/compare-urls.sh <old-base> <apex-base> with the reviewed redirects of
#      deploy/prod/old-site-redirects.caddy; its report is kept and its path printed (attach it to the cut-over);
#   2. /rss.xml is RSS 2.0 with items, every item link on <apex-base>;
#   3. the feed's first three posts: og:title, og:image, a canonical link on <apex-base>, no X-Robots-Tag;
#   4. <scheme>://www.<apex>/x and <scheme>://beta.<apex>/x answer 301 to https://<apex host>/x, the query kept (Caddy
#      names no port, so the expected target has none);
#   5. /robots.txt allows crawling and names <apex-base>/sitemap.xml; / sends no X-Robots-Tag;
#   6. deploy/prod/test/check-launch.sh <apex-base> --expect-indexing (its own lines, then one summary line).
# Needs curl and Node 22 (for the comparison). Read-only except the launch check's failed logins of an unknown address,
# which block logins from this machine for up to 15 minutes (check-launch.sh).
# Exit: 0 every check passed, 1 a check failed, 2 usage.
set -eu

usage() {
  echo "Usage: check-cutover.sh <apex-base> <old-base> [--insecure]" >&2
  exit 2
}

[ $# -ge 2 ] || usage
base="${1%/}"
old="${2%/}"
shift 2
for url in "$base" "$old"; do
  case "$url" in
    http://*/* | https://*/*) usage ;;
    http://?* | https://?*) ;;
    *) usage ;;
  esac
done
curl_insecure=""
insecure_flag=""
for arg in "$@"; do
  case "$arg" in
    --insecure)
      curl_insecure="-k"
      insecure_flag="--insecure"
      ;;
    *) usage ;;
  esac
done

root="$(cd "$(dirname "$0")/.." && pwd)"
scheme="${base%%://*}"
hostport="${base#*://}"
host="${hostport%%:*}"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failures=0
ok() { echo "ok    $*"; }
fail() {
  echo "FAIL  $*"
  failures=$((failures + 1))
}

# fetch <name> <url> [curl arguments...]: headers into $work/<name>.h, body into $work/<name>.b; prints the status.
fetch() {
  _name=$1 _url=$2
  shift 2
  : >"$work/$_name.h"
  : >"$work/$_name.b"
  _code=$(curl -sS $curl_insecure --max-time 20 -D "$work/$_name.h" -o "$work/$_name.b" -w '%{http_code}' "$@" \
    "$_url" 2>"$work/$_name.e" </dev/null) || true
  echo "${_code:-000}"
}
# header <name> <field>: the value of the first such header (case-insensitive name), without the line end.
header() {
  awk -v f="$(echo "$2" | tr 'A-Z' 'a-z')" 'BEGIN { FS = ":" } {
    n = tolower($1); sub(/\r$/, "")
    if (n == f) { v = substr($0, length($1) + 2); sub(/^[ \t]+/, "", v); print v; exit }
  }' "$work/$1.h"
}
# tag_attribute <name> <tag pattern> <attribute>: the attribute's value (in double or single quotes) in the first tag
# of the body that matches.
tag_attribute() {
  tr '\n' ' ' <"$work/$1.b" | { grep -Eio "$2" || true; } | head -n 1 |
    sed -n -e "s/.*[[:space:]]$3=\"\([^\"]*\)\".*/\1/p" -e t -e "s/.*[[:space:]]$3='\([^']*\)'.*/\1/p"
}
# starts_with <text> <prefix>
starts_with() {
  case "$1" in
    "$2"*) return 0 ;;
    *) return 1 ;;
  esac
}
# on_base / off_base: the lines of stdin that start (do not start) with "<apex-base>/".
on_base() { awk -v p="$base/" 'index($0, p) == 1'; }
off_base() { awk -v p="$base/" 'index($0, p) != 1'; }

echo "Cut-over check of $base (old site $old)"

# 1. The URL comparison of the old site against the apex.
report=$(mktemp "${TMPDIR:-/tmp}/check-cutover-report.XXXXXX")
set -- "$old" "$base" --report "$report"
[ -n "$insecure_flag" ] && set -- "$@" "$insecure_flag"
redirects="$root/deploy/prod/old-site-redirects.caddy"
[ -f "$redirects" ] && set -- "$@" --expected-redirects "$redirects"
compare_status=0
sh "$root/scripts/compare-urls.sh" "$@" >"$work/compare.out" 2>"$work/compare.err" || compare_status=$?
summary=$(sed -n 's/^\*\*Summary:\*\* //p' "$report" | head -n 1)
case "$compare_status" in
  0) ok "URL comparison: $summary (report $report)" ;;
  1) fail "URL comparison: $summary (report $report)" ;;
  *) fail "URL comparison could not run: $(head -n 1 "$work/compare.err")" ;;
esac

# 2. The feed: RSS 2.0, with items, every link on the apex.
status=$(fetch rss "$base/rss.xml")
# One line per <item> (the CDATA markers dropped), then each item's <link> text with &amp; decoded.
tr -d '\r' <"$work/rss.b" | tr '\n' ' ' | sed 's/<!\[CDATA\[//g; s/\]\]>//g; s/<item[ >]/\
&/g' | { grep '^<item[ >]' || true; } >"$work/items"
sed -n 's/^<item[ >].*<link>\([^<]*\)<\/link>.*$/\1/p' "$work/items" |
  sed 's/^[[:space:]]*//; s/[[:space:]]*$//; s/&amp;/\&/g' >"$work/links"
items=$(wc -l <"$work/items" | tr -d ' ')
links=$(wc -l <"$work/links" | tr -d ' ')
if [ "$status" != 200 ]; then
  fail "/rss.xml answers $status, expected 200"
elif ! grep -Eq "<rss[^>]*version=[\"']2\.0[\"']" "$work/rss.b"; then
  fail "/rss.xml is not RSS 2.0"
elif [ "$links" -eq 0 ]; then
  fail "/rss.xml has no item with a link"
else
  off=$(off_base <"$work/links" | head -n 1)
  others=$(off_base <"$work/links" | wc -l | tr -d ' ')
  if [ -n "$off" ]; then
    fail "/rss.xml: $others of $links item links are not on $base, first $off"
  elif [ "$items" -gt "$links" ]; then
    fail "/rss.xml: $((items - links)) of $items items have no link"
  else
    ok "/rss.xml is RSS 2.0 with $links items, every link on $base"
  fi
fi

# 3. The first three posts of the feed: share preview tags and an apex canonical, indexable.
on_base <"$work/links" | head -n 3 >"$work/posts"
[ -s "$work/posts" ] || fail "no post page to check (the feed has no link on $base)"
while IFS= read -r link; do
  path="${link#"$base"}"
  status=$(fetch post "$link" -H 'Accept: text/html')
  if [ "$status" != 200 ]; then
    fail "$path answers $status, expected 200"
    continue
  fi
  problems=""
  og_title=$(tag_attribute post "<meta[^>]*property=[\"']og:title[\"'][^>]*>" content)
  [ -n "$og_title" ] || problems="$problems, no og:title"
  og_image=$(tag_attribute post "<meta[^>]*property=[\"']og:image[\"'][^>]*>" content)
  [ -n "$og_image" ] || problems="$problems, no og:image"
  canonical=$(tag_attribute post "<link[^>]*rel=[\"']canonical[\"'][^>]*>" href)
  if [ -z "$canonical" ]; then
    problems="$problems, no canonical link"
  elif ! starts_with "$canonical" "$base/"; then
    problems="$problems, canonical $canonical not on $base"
  fi
  robots=$(header post X-Robots-Tag)
  [ -z "$robots" ] || problems="$problems, X-Robots-Tag: $robots"
  if [ -n "$problems" ]; then
    fail "$path:${problems#,}"
  else
    ok "$path: og:title \"$og_title\", og:image, canonical $canonical"
  fi
done <"$work/posts"

# 4. The redirect hosts (REDIRECT_HOSTS): one 301 to the same path and query on the apex.
for sub in www beta; do
  url="$scheme://$sub.$hostport/x?check=cutover"
  expected="https://$host/x?check=cutover"
  status=$(fetch redirect "$url")
  location=$(header redirect Location)
  if [ "$status" = 301 ] && [ "$location" = "$expected" ]; then
    ok "$url answers 301 to $expected"
  elif [ "$status" = 000 ]; then
    fail "$url did not answer: $(head -n 1 "$work/redirect.e")"
  else
    fail "$url answers $status${location:+ to $location}, expected 301 to $expected"
  fi
done

# 5. Search engines may come in: robots.txt allows and names the sitemap; the home page sends no X-Robots-Tag.
status=$(fetch robots "$base/robots.txt")
tr -d '\r' <"$work/robots.b" >"$work/robots.txt"
sitemap=$(grep -i '^Sitemap:' "$work/robots.txt" | head -n 1 | sed 's/^[^:]*:[[:space:]]*//; s/[[:space:]]*$//' || true)
if [ "$status" != 200 ]; then
  fail "/robots.txt answers $status, expected 200"
elif grep -Eiq '^Disallow:[[:space:]]*/[[:space:]]*$' "$work/robots.txt"; then
  fail "/robots.txt disallows everything (is SITE_BETA still true?)"
elif [ "$sitemap" != "$base/sitemap.xml" ]; then
  fail "/robots.txt names the sitemap '${sitemap:-<none>}', expected $base/sitemap.xml"
else
  ok "/robots.txt allows crawling and names $sitemap"
fi
status=$(fetch home "$base/" -H 'Accept: text/html')
robots=$(header home X-Robots-Tag)
if [ "$status" != 200 ]; then
  fail "/ answers $status, expected 200"
elif [ -n "$robots" ]; then
  fail "/ sends X-Robots-Tag: $robots (is SITE_BETA still true?)"
else
  ok "/ sends no X-Robots-Tag"
fi

# 6. The launch check of MIG-05, in its indexing mode.
set -- "$base" --expect-indexing
[ -n "$insecure_flag" ] && set -- "$@" "$insecure_flag"
if sh "$root/deploy/prod/test/check-launch.sh" "$@"; then
  ok "launch check (check-launch.sh --expect-indexing)"
else
  fail "launch check (check-launch.sh --expect-indexing): see its lines above"
fi

echo "Cut-over check: $failures failed"
[ "$failures" -eq 0 ]
