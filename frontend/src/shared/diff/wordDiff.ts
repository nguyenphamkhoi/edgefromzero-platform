/**
 * ADM-07, decision 28: a small word-level diff written in the project (no library). The texts are split into words at
 * whitespace, so a change of spacing alone marks nothing. Myers' algorithm finds the fewest inserted and deleted words;
 * the common start and end are trimmed first, and a change of more than `MAX_EDITS` words is shown as one deleted and
 * one inserted run, so memory stays small.
 */

export type DiffKind = 'same' | 'insert' | 'delete';

/** A run of words of one kind, joined by single spaces. */
export interface DiffPart {
  kind: DiffKind;
  text: string;
}

export type WordDiff =
  | { mode: 'inline'; parts: DiffPart[] }
  /** Above the cap: both texts as they are, without marks. */
  | { mode: 'side-by-side'; oldText: string; newText: string };

/** Above this many words in both texts together the diff is shown side by side without marks (ADM-07 §3). */
export const WORD_CAP = 20_000;

/** The most inserted plus deleted words that are marked one by one (bounds Myers' memory to about 4 MB). */
export const MAX_EDITS = 2_000;

export function splitWords(text: string): string[] {
  return text.split(/\s+/).filter((word) => word !== '');
}

export function wordDiff(oldText: string, newText: string): WordDiff {
  const a = splitWords(oldText);
  const b = splitWords(newText);
  if (a.length + b.length > WORD_CAP) {
    return { mode: 'side-by-side', oldText, newText };
  }
  return { mode: 'inline', parts: merge(diffWords(a, b)) };
}

interface Op {
  kind: DiffKind;
  word: string;
}

function diffWords(a: string[], b: string[]): Op[] {
  let start = 0;
  while (start < a.length && start < b.length && a[start] === b[start]) start++;
  let endA = a.length;
  let endB = b.length;
  while (endA > start && endB > start && a[endA - 1] === b[endB - 1]) {
    endA--;
    endB--;
  }
  const same = (words: string[]): Op[] => words.map((word) => ({ kind: 'same', word }));
  const midA = a.slice(start, endA);
  const midB = b.slice(start, endB);
  const middle = myers(midA, midB) ?? [
    ...midA.map((word): Op => ({ kind: 'delete', word })),
    ...midB.map((word): Op => ({ kind: 'insert', word })),
  ];
  return [...same(a.slice(0, start)), ...middle, ...same(a.slice(endA))];
}

/** The word at `index`, which the callers keep in range (the index type allows `undefined`). */
function wordAt(words: string[], index: number): string {
  return words[index] ?? '';
}

/** Myers' O(ND) diff; null when more than `MAX_EDITS` edits are needed. */
function myers(a: string[], b: string[]): Op[] | null {
  const n = a.length;
  const m = b.length;
  if (n === 0 || m === 0) {
    return [...a.map((word): Op => ({ kind: 'delete', word })), ...b.map((word): Op => ({ kind: 'insert', word }))];
  }
  // trace[d][k + d] is the furthest x reached on diagonal k after d edits.
  const trace: Int32Array[] = [];
  const at = (d: number, k: number): number => trace[d]?.[k + d] ?? 0;
  const limit = Math.min(n + m, MAX_EDITS);
  let found = -1;
  for (let d = 0; d <= limit && found < 0; d++) {
    const row = new Int32Array(2 * d + 1);
    for (let k = -d; k <= d; k += 2) {
      let x: number;
      if (d === 0) x = 0;
      else if (k === -d || (k !== d && at(d - 1, k - 1) < at(d - 1, k + 1))) x = at(d - 1, k + 1);
      else x = at(d - 1, k - 1) + 1;
      let y = x - k;
      while (x < n && y < m && wordAt(a, x) === wordAt(b, y)) {
        x++;
        y++;
      }
      row[k + d] = x;
      if (x >= n && y >= m) found = d;
    }
    trace.push(row);
  }
  if (found < 0) return null;

  const ops: Op[] = [];
  let x = n;
  let y = m;
  for (let d = found; d > 0; d--) {
    const k = x - y;
    const down = k === -d || (k !== d && at(d - 1, k - 1) < at(d - 1, k + 1));
    const prevK = down ? k + 1 : k - 1;
    const prevX = at(d - 1, prevK);
    const prevY = prevX - prevK;
    while (x > prevX && y > prevY) {
      ops.push({ kind: 'same', word: wordAt(a, x - 1) });
      x--;
      y--;
    }
    if (down) {
      ops.push({ kind: 'insert', word: wordAt(b, y - 1) });
      y--;
    } else {
      ops.push({ kind: 'delete', word: wordAt(a, x - 1) });
      x--;
    }
  }
  while (x > 0 && y > 0) {
    ops.push({ kind: 'same', word: wordAt(a, x - 1) });
    x--;
    y--;
  }
  return ops.reverse();
}

function merge(ops: Op[]): DiffPart[] {
  const parts: DiffPart[] = [];
  for (const op of ops) {
    const last = parts[parts.length - 1];
    if (last?.kind === op.kind) last.text += ` ${op.word}`;
    else parts.push({ kind: op.kind, text: op.word });
  }
  return parts;
}

const BLOCKS = new Set([
  'ADDRESS',
  'BLOCKQUOTE',
  'BR',
  'DD',
  'DIV',
  'DL',
  'DT',
  'FIGCAPTION',
  'FIGURE',
  'H1',
  'H2',
  'H3',
  'H4',
  'H5',
  'H6',
  'HR',
  'LI',
  'OL',
  'P',
  'PRE',
  'TABLE',
  'TD',
  'TH',
  'TR',
  'UL',
]);

/** The plain text of sanitized HTML, with a space at every block boundary so words of two paragraphs stay apart. */
export function htmlToText(html: string): string {
  const body = new DOMParser().parseFromString(html, 'text/html').body;
  const out: string[] = [];
  const walk = (node: Node) => {
    if (node.nodeType === Node.TEXT_NODE) {
      out.push(node.nodeValue ?? '');
      return;
    }
    const block = node instanceof Element && BLOCKS.has(node.tagName);
    if (block) out.push(' ');
    node.childNodes.forEach(walk);
    if (block) out.push(' ');
  };
  walk(body);
  return out.join('').replace(/\s+/g, ' ').trim();
}
