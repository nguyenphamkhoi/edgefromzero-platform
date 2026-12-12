#!/bin/sh
# Asserts that the addresses of the old site answer as MIG-02 says (Phase 4 decision 13): Pagefind's files 410, the
# old sitemap parts and index 301 to /sitemap.xml, /rss.xml 200, <path>/index.html 301 to <path>/ (query kept), the
# bare forms 301 to the slash form, numbered post-list pages 301 to /posts/?page=<n>, the Series and Topics index paths
# 301 to /posts/, and every line of the reviewed redirect file its own 301. Each redirect must reach a page that answers
# 200 in that one hop. Stops at the first difference.
#
#   check-old-paths.sh <base> [--insecure] [--redirects <file>]    base: scheme and host, e.g. https://localhost
#   check-old-paths.sh --lint-only [--redirects <file>]            only the format of the redirect file, no request
#
# The redirect file defaults to deploy/prod/old-site-redirects.caddy. Exit 0 all as expected, 1 a difference (or an
# invalid redirect file), 2 a usage error.
set -eu

usage() {
  echo "Usage: check-old-paths.sh <base> [--insecure] [--redirects <file>] | --lint-only [--redirects <file>]" >&2
  exit 2
}

base=""
insecure=""
lint_only=0
redirects="$(cd "$(dirname "$0")/.." && pwd)/old-site-redirects.caddy"
while [ $# -gt 0 ]; do
  case "$1" in
    --insecure) insecure="-k" ;;
    --lint-only) lint_only=1 ;;
    --redirects)
      [ $# -ge 2 ] || usage
      redirects="$2"
      shift
      ;;
    -*) usage ;;
    *)
      [ -z "$base" ] || usage
      base="$1"
      ;;
  esac
  shift
done
if [ "$lint_only" -eq 1 ]; then
  [ -z "$base" ] || usage
else
  case "$base" in
    http://?* | https://?*) ;;
    *) usage ;;
  esac
  base="${base%/}"
  case "${base#*://}" in
    */* | *\?* | *\#*) usage ;;
  esac
fi
[ -r "$redirects" ] || { echo "check-old-paths: cannot read $redirects" >&2; exit 2; }

fail() {
  echo "check-old-paths: FAIL $*" >&2
  exit 1
}

# The redirect file: "redir <from> <to> 301" per line, a "#" comment from the start or after a space. <from> one exact
# path; <to> a path on this site (one leading "/", an optional query), never a host or a placeholder.
pairs="$(mktemp)"
work="$(mktemp -d)"
trap 'rm -rf "$pairs" "$work"' EXIT
n=0
while IFS= read -r raw || [ -n "$raw" ]; do
  n=$((n + 1))
  line="$(printf '%s\n' "$raw" |
    sed -e 's/^#.*//' -e 's/[[:space:]]#.*//' -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//')"
  [ -n "$line" ] || continue
  set -f
  # shellcheck disable=SC2086 # split the line into its words on purpose
  set -- $line
  set +f
  [ $# -eq 4 ] && [ "$1" = "redir" ] && [ "$4" = "301" ] ||
    fail "$redirects line $n: not \"redir <from> <to> 301\": $raw"
  from="$2"
  to="$3"
  case "$from" in
    //* | *[*?#{}\\]*) fail "$redirects line $n: <from> must be one exact path: $from" ;;
    /*) ;;
    *) fail "$redirects line $n: <from> must start with /: $from" ;;
  esac
  case "$to" in
    //* | *[{}\\]* | *[[:cntrl:]]*) fail "$redirects line $n: <to> must be a path on this site: $to" ;;
    /*) ;;
    *) fail "$redirects line $n: <to> must be a path on this site, starting with /: $to" ;;
  esac
  if cut -d' ' -f1 "$pairs" | grep -Fx -- "$from" >/dev/null; then
    fail "$redirects line $n: $from is listed twice"
  fi
  printf '%s %s\n' "$from" "$to" >>"$pairs"
done <"$redirects"
listed="$(wc -l <"$pairs" | tr -d ' ')"

if [ "$lint_only" -eq 1 ]; then
  echo "check-old-paths: $redirects is valid ($listed redirects)"
  exit 0
fi

host="${base#*://}"
host="${host%%:*}"

# Requests $1 without following a redirect; sets status, location (made relative when it names this host) and size.
request() {
  status="$(curl -sS $insecure --max-time 20 -o "$work/body" -D "$work/headers" -w '%{http_code}' "$base$1")" ||
    fail "$1: no answer from $base"
  location="$(tr -d '\r' <"$work/headers" | sed -n 's/^[Ll][Oo][Cc][Aa][Tt][Ii][Oo][Nn]:[[:space:]]*//p' | tail -n 1)"
  case "$location" in
    "$base"/*) location="${location#"$base"}" ;;
    http://"$host"/* | https://"$host"/* | http://"$host":*/* | https://"$host":*/*)
      location="/${location#*://*/}"
      ;;
  esac
  size="$(wc -c <"$work/body" | tr -d ' ')"
}

checked=0

expect_status() {
  request "$1"
  [ "$status" = "$2" ] || fail "$1: expected $2, got $status${location:+ to $location}"
  checked=$((checked + 1))
  echo "ok   $1 → $status"
}

expect_gone() {
  request "$1"
  [ "$status" = "410" ] || fail "$1: expected 410, got $status${location:+ to $location}"
  [ "$size" = "0" ] || fail "$1: expected an empty body with 410, got $size bytes"
  checked=$((checked + 1))
  echo "ok   $1 → 410"
}

# $1 answers one 301 to $2, and $2 answers 200 (one hop).
expect_redirect() {
  request "$1"
  [ "$status" = "301" ] || fail "$1: expected 301 to $2, got $status${location:+ to $location}"
  [ "$location" = "$2" ] || fail "$1: expected 301 to $2, got 301 to $location"
  request "$2"
  [ "$status" = "200" ] || fail "$1: its target $2 answers $status${location:+ to $location}, not 200 (one hop)"
  checked=$((checked + 1))
  echo "ok   $1 → 301 $2"
}

# The rows of MIG-02 §2, with fixture paths (an old post's Slug, a Series Slug, page numbers).
expect_gone /pagefind/pagefind.js
expect_gone /pagefind/fragment/en_1a2b3c.pf_fragment
expect_redirect /sitemap-0.xml /sitemap.xml
expect_redirect /sitemap-12.xml /sitemap.xml
expect_redirect /sitemap-index.xml /sitemap.xml
expect_status /rss.xml 200
expect_redirect /index.html /
expect_redirect /posts/index.html /posts/
expect_redirect /posts/an-old-post/index.html /posts/an-old-post/
expect_redirect '/posts/an-old-post/index.html?ref=old' '/posts/an-old-post/?ref=old'
expect_redirect /about/index.html /about/
expect_redirect /posts/an-old-post /posts/an-old-post/
expect_redirect /about /about/
expect_redirect /series/start /series/start/
expect_redirect /topics/an-old-topic /topics/an-old-topic/
expect_redirect /posts/2/ '/posts/?page=2'
expect_redirect /posts/2 '/posts/?page=2'
expect_redirect /posts/13/index.html '/posts/?page=13'
for path in /series /series/ /series/index.html /topics /topics/ /topics/index.html; do
  expect_redirect "$path" /posts/
done

# Every line of the reviewed redirect file.
while read -r from to; do
  expect_redirect "$from" "$to"
done <"$pairs"

echo "check-old-paths: $checked old paths as expected on $base ($listed from $redirects)"
