#!/usr/bin/env node
// Native git hooks (core.hooksPath = .claude/hooks/git, set by .claude/setup-local.sh).
// They apply the no-trace rule to every commit and push, whichever tool or person runs git;
// guard-git.mjs only covers the commands the assistant runs, before they run.
//
//   pre-commit           the staged diff adds no line or path naming "claude"/"anthropic" outside .claude/ and
//                        CLAUDE.md (no-trace.mjs)
//   commit-msg <file>    the message (commit or merge) names neither, has no Co-Authored-By trailer, and its subject
//                        is a conventional commit (or a subject git writes itself: Merge …, Revert "…", fixup! …)
//   pre-push             no pushed ref names them, and no push rewrites remote history (force push)
//
// Exit 1 with the reason on stderr blocks the git command.

import { readFileSync } from 'node:fs';
import { FORBIDDEN, TRAILER, git, offendingDiffLines } from '../no-trace.mjs';

const ZERO = /^0+$/;
// Conventional commit subject (docs/CODING_RULES.md → Git & delivery); git's own merge, revert and fixup subjects pass too.
const CONVENTIONAL = /^(feat|fix|docs|chore|refactor|test|build|ci|perf|style|revert)(\([a-z0-9-]+\))?!?: \S.*$/;
const GIT_GENERATED = /^(Merge (branch|remote-tracking branch|tag|commit) |Revert "|(fixup|squash|amend)! )/;

function block(reason) {
  process.stderr.write(`BLOCKED by .claude/hooks/git/guard.mjs: ${reason}\n`);
  process.exit(1);
}

function preCommit() {
  const hits = offendingDiffLines(process.cwd(), true);
  if (hits.length > 0) {
    block(`the commit would add "claude"/"anthropic" outside .claude/ (no-trace rule):\n  ${hits.join('\n  ')}`);
  }
}

function commitMsg(file) {
  const message = readFileSync(file, 'utf8')
    .split('\n')
    .filter((line) => !line.startsWith('#'))
    .join('\n');
  if (FORBIDDEN.test(message)) block('the commit message names "claude" or "anthropic" (no-trace rule).');
  if (TRAILER.test(message)) block('commit messages carry no Co-Authored-By trailer in this repository (no-trace rule).');
  const subject = message.trim().split('\n')[0];
  if (!CONVENTIONAL.test(subject) && !GIT_GENERATED.test(subject)) {
    block(
      `the subject "${subject}" is not a conventional commit (docs/CODING_RULES.md → Git & delivery).\n` +
        '  Expected <type>(<scope>): <summary>, e.g. "feat(identity): IDN-05 log out and revoke the session".',
    );
  }
}

function isAncestor(older, newer) {
  try {
    git(process.cwd(), ['merge-base', '--is-ancestor', older, newer]);
    return true;
  } catch (error) {
    // Exit 1: not an ancestor. Anything else (the remote commit is not fetched yet): leave it to the remote.
    return error.status !== 1;
  }
}

function prePush() {
  const lines = readFileSync(0, 'utf8').split('\n').filter(Boolean);
  for (const line of lines) {
    const [localRef, localSha, remoteRef, remoteSha] = line.split(' ');
    if (FORBIDDEN.test(localRef) || FORBIDDEN.test(remoteRef)) {
      block(`the pushed ref ${remoteRef} names "claude" or "anthropic" (no-trace rule). Rename the branch.`);
    }
    if (!ZERO.test(localSha) && !ZERO.test(remoteSha) && !isAncestor(remoteSha, localSha)) {
      block(`pushing ${remoteRef} would rewrite its history (force push). Stop and ask the user.`);
    }
  }
}

const [hook, ...args] = process.argv.slice(2);
if (hook === 'pre-commit') preCommit();
else if (hook === 'commit-msg') commitMsg(args[0]);
else if (hook === 'pre-push') prePush();
process.exit(0);
