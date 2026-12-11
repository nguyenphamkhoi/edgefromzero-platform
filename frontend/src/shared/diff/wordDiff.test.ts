import { htmlToText, MAX_EDITS, WORD_CAP, wordDiff, type DiffPart } from './wordDiff';

function parts(oldText: string, newText: string): DiffPart[] {
  const diff = wordDiff(oldText, newText);
  if (diff.mode !== 'inline') throw new Error('expected an inline diff');
  return diff.parts;
}

function words(count: number, word = 'w'): string {
  return Array.from({ length: count }, (_, i) => `${word}${i}`).join(' ');
}

describe('wordDiff', () => {
  it('marks nothing when both texts are identical', () => {
    expect(parts('Risk one percent', 'Risk one percent')).toEqual([{ kind: 'same', text: 'Risk one percent' }]);
  });

  it('marks the inserted words when words are added', () => {
    expect(parts('Risk one percent', 'Risk only one percent per trade')).toEqual([
      { kind: 'same', text: 'Risk' },
      { kind: 'insert', text: 'only' },
      { kind: 'same', text: 'one percent' },
      { kind: 'insert', text: 'per trade' },
    ]);
  });

  it('marks the deleted words when words are removed', () => {
    expect(parts('Never move the stop loss', 'Never move stop')).toEqual([
      { kind: 'same', text: 'Never move' },
      { kind: 'delete', text: 'the' },
      { kind: 'same', text: 'stop' },
      { kind: 'delete', text: 'loss' },
    ]);
  });

  it('marks a deletion and an insertion when a word is replaced', () => {
    expect(parts('Gold trends in summer', 'Gold ranges in summer')).toEqual([
      { kind: 'same', text: 'Gold' },
      { kind: 'delete', text: 'trends' },
      { kind: 'insert', text: 'ranges' },
      { kind: 'same', text: 'in summer' },
    ]);
  });

  it('marks nothing when only the whitespace changed', () => {
    expect(parts('Risk  one\npercent ', ' Risk one percent')).toEqual([{ kind: 'same', text: 'Risk one percent' }]);
  });

  it('shows the whole text as inserted when the base is empty', () => {
    expect(parts('', 'A brand new post')).toEqual([{ kind: 'insert', text: 'A brand new post' }]);
    expect(parts('', '')).toEqual([]);
  });

  it('finds the shortest edit when the changes are spread out', () => {
    const result = parts('a b c a b b a', 'c b a b a c');
    const removed = result.filter((p) => p.kind === 'delete').flatMap((p) => p.text.split(' '));
    const added = result.filter((p) => p.kind === 'insert').flatMap((p) => p.text.split(' '));
    expect(removed.length + added.length).toBe(5);
    const rebuiltOld = result.filter((p) => p.kind !== 'insert').map((p) => p.text);
    const rebuiltNew = result.filter((p) => p.kind !== 'delete').map((p) => p.text);
    expect(rebuiltOld.join(' ')).toBe('a b c a b b a');
    expect(rebuiltNew.join(' ')).toBe('c b a b a c');
  });

  it('shows one deleted and one inserted run when the texts differ in more words than are marked one by one', () => {
    const result = parts(words(MAX_EDITS, 'old'), words(MAX_EDITS, 'new'));
    expect(result.map((p) => p.kind)).toEqual(['delete', 'insert']);
  });

  it('shows both texts side by side without marks when they are over the cap', () => {
    const oldText = words(WORD_CAP / 2);
    const newText = `${words(WORD_CAP / 2)} more`;
    expect(wordDiff(oldText, newText)).toEqual({ mode: 'side-by-side', oldText, newText });
    expect(wordDiff(words(WORD_CAP / 2), words(WORD_CAP / 2)).mode).toBe('inline');
  });
});

describe('htmlToText', () => {
  it('keeps the words of two blocks apart and drops the markup when given HTML', () => {
    expect(htmlToText('<h2>Entry</h2><p>Buy the <strong>break</strong>out</p><ul><li>one</li><li>two</li></ul>')).toBe(
      'Entry Buy the breakout one two',
    );
    expect(htmlToText('')).toBe('');
  });
});
