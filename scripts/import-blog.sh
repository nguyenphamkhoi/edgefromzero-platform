#!/bin/sh
# MIG-01 (ADR 0022, ADR 0033): builds the Import bundle of the old static blog.
#
#   sh scripts/import-blog.sh <old-repo> <out-dir> [--skip-build]
#
# Copies <old-repo> to a temporary folder (the original is only read; node_modules and .git are left out), runs
# `npm ci && npm run build` there (skipped with --skip-build, which needs a dist/ in <old-repo>), and writes the bundle
# with scripts/import-blog/build-bundle.mjs: <out-dir>/bundle.json and <out-dir>/posts/<slug>/<images>. Prints the number
# of posts, series and images; exits 1 when a post folder has no built page, 2 on a usage error. Then upload <out-dir> on
# /admin/import/posts (dry run first).
set -eu

usage() {
  echo "Usage: sh scripts/import-blog.sh <old-repo> <out-dir> [--skip-build]" >&2
  exit 2
}

[ $# -ge 2 ] && [ $# -le 3 ] || usage
repo=$1
out=$2
skip_build=false
if [ $# -eq 3 ]; then
  [ "$3" = "--skip-build" ] || usage
  skip_build=true
fi
[ -d "$repo/content/posts" ] || { echo "No content/posts folder in $repo." >&2; exit 2; }
if [ "$skip_build" = true ] && [ ! -d "$repo/dist" ]; then
  echo "--skip-build needs a built dist/ in $repo." >&2
  exit 2
fi
command -v node >/dev/null 2>&1 || { echo "node (22) is needed." >&2; exit 2; }

script_dir=$(cd "$(dirname "$0")" && pwd)
repo_abs=$(cd "$repo" && pwd)
work=$(mktemp -d "${TMPDIR:-/tmp}/import-blog.XXXXXX")
trap 'rm -rf "$work"' EXIT INT TERM

tar -C "$repo_abs" --exclude=./node_modules --exclude=./.git -cf - . | tar -C "$work" -xf -

if [ "$skip_build" = false ]; then
  echo "Building the old site in $work ..."
  (cd "$work" && npm ci && npm run build)
fi

node "$script_dir/import-blog/build-bundle.mjs" "$work" "$out" --git-dir "$repo_abs"
