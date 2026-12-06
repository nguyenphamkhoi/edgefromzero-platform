#!/usr/bin/env node
// PreToolUse hook for the Bash and PowerShell tools (registered in .claude/settings.json, next to guard-git.mjs).
//
// Blocks a command (exit code 2, reason on stderr, which the assistant reads) that writes a file under backend/,
// frontend/src/ or docs/ through the shell: a `>` / `>>` redirection, `tee`, `sed -i`, `perl -i`, or the PowerShell
// cmdlets Set-Content, Add-Content, Out-File. Shell quoting mangles source text (`\s` becomes `s`, a heredoc stops at an
// apostrophe); the Write and Edit tools write the text as given.
// Build output (any target/ folder) and *.log files stay allowed. Everything else passes (exit 0).

import { readFileSync } from 'node:fs';
import { isAbsolute, relative, resolve } from 'node:path';

const PROTECTED = [/^backend\//, /^frontend\/src\//, /^docs\//];
const ALLOWED = [/\/target\//, /\.log$/];
const PATH_TOKEN = String.raw`("[^"]*"|'[^']*'|[^\s;&|<>()]+)`;
const REDIRECT = new RegExp(String.raw`(?:^|[^<>&\d=-])\d?>>?\s*` + PATH_TOKEN, 'gd');
const TEE = new RegExp(String.raw`\btee\s+(?:-[\w-]+\s+)*` + PATH_TOKEN, 'gd');
const IN_PLACE = /\bsed\b[^\n;&|]*\s-[a-zA-Z]*i|\bperl\b[^\n;&|]*\s-[a-zA-Z]*i|\b(?:Set-Content|Add-Content|Out-File)\b/i;

function readInput() {
  try {
    return JSON.parse(readFileSync(0, 'utf8'));
  } catch {
    return null;
  }
}

function block(path) {
  process.stderr.write(
    `BLOCKED by .claude/hooks/guard-writes.mjs: the command writes ${path} through the shell, which mangles backslashes, ` +
      'quotes and $ in source text. Write the file with the Write or Edit tool instead.\n',
  );
  process.exit(2);
}

// Heredoc bodies are text, not commands: drop them so an arrow ("->") in a body is not read as a redirection.
function stripHeredocBodies(command) {
  return command.replace(/<<-?\s*(["']?)(\w+)\1[^\n]*\n[\s\S]*?\n\s*\2\s*(?=\n|$)/g, (match) => match.split('\n')[0]);
}

// Blanks the inside of quoted strings (same length, quotes kept), so a commit message or an echo text that mentions
// "sed -i" or "> docs/" is not read as a command; paths are still taken from the original text at the same position.
function maskQuoted(command) {
  let out = '';
  let quote = null;
  for (let i = 0; i < command.length; i++) {
    const c = command[i];
    if (quote) {
      if (c === quote) quote = null;
      else if (quote === '"' && c === '\\' && i + 1 < command.length) {
        out += '__';
        i++;
        continue;
      } else {
        out += c === '\n' ? '\n' : '_';
        continue;
      }
    } else if (c === '"' || c === "'") quote = c;
    out += c;
  }
  return out;
}

function unquote(token) {
  return token.replace(/^["']|["']$/g, '');
}

// Git Bash writes C:\x as /c/x.
function toNative(path) {
  return path.replace(/^\/([a-zA-Z])(?=\/|$)/, '$1:');
}

function baseDir(command, input, index) {
  const start = input.cwd || process.env.CLAUDE_PROJECT_DIR || process.cwd();
  let dir = start;
  for (const cd of command.slice(0, index).matchAll(/(?:^|[;&|\n]\s*)(?:cd|Set-Location|pushd)\s+("[^"]*"|'[^']*'|[^\s;&|]+)/g)) {
    dir = resolve(dir, toNative(unquote(cd[1])));
  }
  return dir;
}

function protectedPath(token, dir, root) {
  const raw = unquote(token);
  if (!raw || /^[$~&-]/.test(raw) || raw === '/dev/null') return null;
  const abs = resolve(dir, toNative(raw));
  const rel = relative(root, abs).replaceAll('\\', '/');
  if (!rel || rel.startsWith('..') || isAbsolute(rel)) return null;
  const key = process.platform === 'win32' ? rel.toLowerCase() : rel;
  if (!PROTECTED.some((p) => p.test(key)) || ALLOWED.some((p) => p.test(`/${key}`))) return null;
  return rel;
}

const input = readInput();
const original = input?.tool_input?.command;
if (typeof original !== 'string') process.exit(0);

const command = stripHeredocBodies(original);
const masked = maskQuoted(command);
const root = process.env.CLAUDE_PROJECT_DIR || input.cwd || process.cwd();

for (const pattern of [REDIRECT, TEE]) {
  for (const match of masked.matchAll(pattern)) {
    const [start, end] = match.indices[1];
    const hit = protectedPath(command.slice(start, end), baseDir(command, input, match.index), root);
    if (hit) block(hit);
  }
}

// In-place editors: any path argument of that command segment.
for (const segment of masked.matchAll(/[^;&|\n]+/g)) {
  if (IN_PLACE.test(segment[0])) {
    const text = command.slice(segment.index, segment.index + segment[0].length);
    for (const token of text.matchAll(new RegExp(PATH_TOKEN, 'g'))) {
      const hit = protectedPath(token[1], baseDir(command, input, segment.index), root);
      if (hit) block(hit);
    }
  }
}

process.exit(0);
