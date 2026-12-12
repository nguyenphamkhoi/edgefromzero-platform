#!/bin/sh
# MIG-03 URL comparison (Phase 4 decision 15): compares every URL of the old site's sitemap and feed with the new site's
# answer (status, title, meta description, og:title, og:image, canonical) and writes a Markdown report.
#
#   sh scripts/compare-urls.sh <old-base> <new-base> [--insecure] [--report <file>] [--expected-redirects <file>]
#       [--site-name <name>]
#
# --insecure accepts a self-signed certificate (the local stack); --expected-redirects reads MIG-02's
# deploy/prod/old-site-redirects.caddy. Exit 0 all green, 1 any difference, 2 a usage or network error.
# Needs Node 22 (built-in fetch); the tests: node --test 'scripts/compare-urls/**/*.test.mjs'.
set -eu

if ! command -v node >/dev/null 2>&1; then
    echo "compare-urls: Node 22 is needed (node not found)" >&2
    exit 2
fi

exec node "$(dirname "$0")/compare-urls/compare-urls.mjs" "$@"
