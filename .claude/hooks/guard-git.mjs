#!/usr/bin/env node
// PreToolUse hook for the Bash and PowerShell tools (registered in .claude/settings.json).
//
// Blocks a command (exit code 2, reason on stderr, which the assistant reads) when:
//   1. a git commit / merge / tag / branch / switch / checkout / push command names "claude" or "anthropic"
//      in its text (message, branch name), or a commit message carries a Co-Authored-By trailer;
//   2. a git commit would record a line or a path naming them, outside the .claude/ folder
//      (the staged diff; with -a also the unstaged changes; with -F the message file);
//   3. `git add` and `git commit` run in the same command (the staged diff cannot be checked beforehand);
//   4. a command destroys history or work: git push --force, git reset --hard, git clean -f.
// Everything else passes (exit 0). Paths that merely contain ".claude" or "/claude/" are ignored.

import { readFileSync, existsSync } from 'node:fs';
import { resolve } from 'node:path';
import { FORBIDDEN, TRAILER, offendingDiffLines } from './no-trace.mjs';

const WRITE_SUBCOMMANDS = new Set(['commit', 'merge', 'tag', 'branch', 'switch', 'checkout', 'push', 'notes']);
const MESSAGE_SUBCOMMANDS = new Set(['commit', 'merge', 'tag', 'notes']);
// `git` followed by global options (-C <dir>, -c <k=v>, --long-option) and then the subcommand.
const GIT_INVOCATION =
  /\bgit((?:\s+(?:-C\s+(?:"[^"]*"|'[^']*'|[^\s;&|]+)|-c\s+[^\s;&|]+|--[\w-]+(?:=[^\s;&|]+)?))*)\s+([a-z][\w-]*)/g;

function readInput() {
  try {
    return JSON.parse(readFileSync(0, 'utf8'));
  } catch {
    return null;
  }
}

function block(reason) {
  process.stderr.write(`BLOCKED by .claude/hooks/guard-git.mjs: ${reason}\n`);
  process.exit(2);
}

// Removes path tokens that legitimately contain the word: the .claude/ folder, CLAUDE.md, temp dirs named claude.
function stripAllowedPaths(text) {
  return text
    .replace(/[^\s"'=]*[\\/]\.?claude(?:[\\/][^\s"']*|(?=[\s"')]|$))/gi, ' ')
    .replace(/(^|[\s"'=:()])\.claude\b[^\s"']*/gi, '$1')
    .replace(/\bCLAUDE\.md\b/gi, ' ');
}

function unquote(token) {
  return token.replace(/^["']|["']$/g, '');
}

function gitInvocations(command) {
  const found = [];
  for (const match of command.matchAll(GIT_INVOCATION)) {
    const dirMatch = /-C\s+("[^"]*"|'[^']*'|[^\s;&|]+)/.exec(match[1] ?? '');
    found.push({ subcommand: match[2], dir: dirMatch ? unquote(dirMatch[1]) : null, index: match.index });
  }
  return found;
}

function workingDir(command, input, invocation) {
  const base = input.cwd || process.env.CLAUDE_PROJECT_DIR || process.cwd();
  if (invocation.dir) return resolve(base, invocation.dir);
  const cd = /(?:^|[;&|]\s*)(?:cd|Set-Location)\s+("[^"]*"|'[^']*'|[^\s;&|]+)/.exec(command.slice(0, invocation.index));
  return cd ? resolve(base, unquote(cd[1])) : base;
}

function messageFile(command, dir) {
  const match = /\s(?:-F|--file)(?:=|\s+)("[^"]*"|'[^']*'|[^\s;&|]+)/.exec(command);
  if (!match) return null;
  const path = resolve(dir, unquote(match[1]));
  return existsSync(path) ? readFileSync(path, 'utf8') : null;
}

const input = readInput();
const command = input?.tool_input?.command;
if (typeof command !== 'string' || !/\bgit\b/.test(command)) process.exit(0);

const visible = stripAllowedPaths(command);
const invocations = gitInvocations(command);
const subcommands = new Set(invocations.map((i) => i.subcommand));

// Rule 4: history- or work-destroying commands.
if (/\bgit\b[^\n;&|]*\bpush\b[^\n;&|]*(?:\s--force(?:-with-lease|-if-includes)?\b|\s-[a-zA-Z]*f\b|\s\+[^\s]+)/.test(command)) {
  block('force push is not allowed. Push normally; if the remote rejects it, stop and ask the user.');
}
if (/\bgit\b[^\n;&|]*\breset\b[^\n;&|]*--hard\b/.test(command)) {
  block('git reset --hard discards work. Ask the user, who can run it by hand if they really want it.');
}
if (/\bgit\b[^\n;&|]*\bclean\b[^\n;&|]*\s-[a-zA-Z]*f/.test(command)) {
  block('git clean -f deletes untracked files. Show `git clean -n` to the user and let them decide.');
}

// Rule 1: the command text itself (commit/merge/tag message, branch name).
if ([...subcommands].some((s) => WRITE_SUBCOMMANDS.has(s)) && FORBIDDEN.test(visible)) {
  block('the git command names "claude" or "anthropic" (message or branch name). Remove it (no-trace rule, ~/.claude/CLAUDE.md).');
}
if ([...subcommands].some((s) => MESSAGE_SUBCOMMANDS.has(s)) && TRAILER.test(command)) {
  block('commit messages carry no Co-Authored-By trailer in this repository (no-trace rule).');
}

// Rules 2 and 3: what a commit would record.
const commit = invocations.find((i) => i.subcommand === 'commit');
if (commit) {
  if (subcommands.has('add')) {
    block('run `git add` in one command and `git commit` in the next, so the staged diff can be checked first.');
  }
  const dir = workingDir(command, input, commit);
  const all = /\scommit\b[^\n;&|]*(?:\s-[a-zA-Z]*a[a-zA-Z]*\b|\s--all\b)/.test(command);
  const hits = [...offendingDiffLines(dir, true), ...(all ? offendingDiffLines(dir, false) : [])];
  if (hits.length > 0) {
    block(`the commit would add "claude"/"anthropic" outside .claude/ (no-trace rule):\n  ${hits.join('\n  ')}`);
  }
  const message = messageFile(command, dir);
  if (message && (FORBIDDEN.test(message) || TRAILER.test(message))) {
    block('the commit message file names "claude"/"anthropic" or carries a Co-Authored-By trailer (no-trace rule).');
  }
}

process.exit(0);
