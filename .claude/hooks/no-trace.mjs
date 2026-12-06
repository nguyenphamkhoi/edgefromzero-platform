// No-trace checks shared by guard-git.mjs (assistant tool hook) and git/*.mjs (native git hooks, any tool).

import { execFileSync } from 'node:child_process';

export const FORBIDDEN = /claude|anthropic/i;
export const TRAILER = /co-authored-by/i;

export function git(dir, args) {
  return execFileSync('git', args, { cwd: dir, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'], maxBuffer: 64 * 1024 * 1024 });
}

// Lines a commit would add (and the paths it touches) that name the forbidden words, outside .claude/ and CLAUDE.md
// (committed on purpose in this repository, see the top of CLAUDE.md). Nothing else is exempt.
export function offendingDiffLines(dir, staged) {
  let top;
  try {
    top = git(dir, ['rev-parse', '--show-toplevel']).trim();
  } catch {
    return [];
  }
  const args = ['diff', '--no-color', '--unified=0', '--no-ext-diff'];
  if (staged) args.push('--cached');
  args.push('--', '.', ':(exclude).claude', ':(exclude)CLAUDE.md');
  let diff;
  try {
    diff = git(top, args);
  } catch {
    return [];
  }
  const hits = [];
  let file = '';
  for (const line of diff.split('\n')) {
    if (line.startsWith('diff --git ')) {
      file = line.replace(/^diff --git a\/.* b\//, '');
      if (FORBIDDEN.test(file)) hits.push(`${file}: (file path)`);
    } else if (line.startsWith('+') && !line.startsWith('+++') && FORBIDDEN.test(line)) {
      hits.push(`${file}: ${line.slice(1).trim().slice(0, 120)}`);
    }
    if (hits.length >= 5) break;
  }
  return hits;
}
