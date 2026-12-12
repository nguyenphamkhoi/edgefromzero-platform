import { MAX_ANSWERS, answersForSetup, withAnswer } from './schemas';
import type { ChecklistAnswerValue, ChecklistItem } from './types';

const trend: ChecklistItem = { itemKey: 'rule:s1:1', text: 'Trend on H4', source: 'SETUP_RULE' };
const volume: ChecklistItem = { itemKey: 'rule:s1:2', text: 'Volume rises', source: 'SETUP_RULE' };
const avoid: ChecklistItem = { itemKey: 'avoid:m1', text: 'Avoid: Moved the stop', source: 'AVOID_MISTAKE' };

const answers: ChecklistAnswerValue[] = [
  { itemKey: 'rule:s2:1', itemText: 'Above the VWAP', answer: 'YES' },
  { itemKey: 'avoid:m1', itemText: 'Avoid: Moved the stop', answer: 'NO' },
  { itemKey: 'rule:s1:1', itemText: 'Trend on H1', answer: 'NA' },
];

describe('answersForSetup', () => {
  it('keeps the avoid answers and the rule answers of the setup when a setup is chosen', () => {
    expect(answersForSetup(answers, 's1').map((answer) => answer.itemKey)).toEqual(['avoid:m1', 'rule:s1:1']);
  });

  it('keeps only the avoid answers when no setup is chosen', () => {
    expect(answersForSetup(answers, '').map((answer) => answer.itemKey)).toEqual(['avoid:m1']);
  });
});

describe('withAnswer', () => {
  it('orders the answers as the items and keeps the others after them when an item is answered', () => {
    const next = withAnswer(answers, [trend, volume, avoid], volume, 'YES');

    expect(next).toEqual([
      { itemKey: 'rule:s1:1', itemText: 'Trend on H1', answer: 'NA' },
      { itemKey: 'rule:s1:2', itemText: 'Volume rises', answer: 'YES' },
      { itemKey: 'avoid:m1', itemText: 'Avoid: Moved the stop', answer: 'NO' },
      { itemKey: 'rule:s2:1', itemText: 'Above the VWAP', answer: 'YES' },
    ]);
  });

  it('takes the current text when a stored answer is changed', () => {
    const next = withAnswer(answers, [trend], trend, 'YES');

    expect(next[0]).toEqual({ itemKey: 'rule:s1:1', itemText: 'Trend on H4', answer: 'YES' });
  });

  it('drops the answer when it is cleared', () => {
    const next = withAnswer(answers, [trend, avoid], avoid, null);

    expect(next.map((answer) => answer.itemKey)).toEqual(['rule:s1:1', 'rule:s2:1']);
  });

  it('keeps the listed answers and cuts the earlier ones at the limit when the plan holds too many', () => {
    const earlier: ChecklistAnswerValue[] = Array.from({ length: MAX_ANSWERS }, (_, index) => ({
      itemKey: `avoid:old${index}`,
      itemText: `Avoid: Old ${index}`,
      answer: 'YES',
    }));

    const next = withAnswer(earlier, [trend], trend, 'NO');

    expect(next).toHaveLength(MAX_ANSWERS);
    expect(next[0]).toEqual({ itemKey: 'rule:s1:1', itemText: 'Trend on H4', answer: 'NO' });
    expect(next.at(-1)?.itemKey).toBe(`avoid:old${MAX_ANSWERS - 2}`);
  });
});
