#!/bin/sh
# Local setup for this clone. Run it once after cloning.
#
#   .claude/setup-local.sh          install this repository's git hooks (core.hooksPath = .claude/hooks/git)
#   .claude/setup-local.sh check    exit 1 if the hooks are not installed
#
# The hooks apply the no-trace rule to every commit and push, whichever tool runs git (CLAUDE.md, .claude/README.md).
# This script installs nothing outside this repository: no global skills and no global rules. Their only source is the
# EduMng repository, whose own setup-local.sh installs them.
set -eu

HOOKS=.claude/hooks/git

cd "$(git rev-parse --show-toplevel)"

if [ "${1:-}" = check ]; then
  if [ "$(git config --get core.hooksPath || true)" != "$HOOKS" ]; then
    echo "git hooks not installed (core.hooksPath is not $HOOKS): run .claude/setup-local.sh"
    exit 1
  fi
  command -v node >/dev/null 2>&1 || { echo "node is missing: the git hooks need it"; exit 1; }
  echo "local setup OK"
  exit 0
fi

chmod +x "$HOOKS"/pre-commit "$HOOKS"/commit-msg "$HOOKS"/pre-push
git config core.hooksPath "$HOOKS"
echo "git hooks: core.hooksPath = $HOOKS"
