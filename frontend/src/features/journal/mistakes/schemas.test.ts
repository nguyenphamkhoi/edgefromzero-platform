import {
  mergeTargets,
  mistakeSchema,
  pickerMistakes,
  toChoices,
  toReplaceRequest,
  tradeMistakeChoiceSchema,
  tradeMistakesSchema,
} from './schemas';
import type { Mistake, TradeMistake } from './types';

const mistake = (id: string, retired = false): Mistake => ({
  id,
  group: 'EXECUTION',
  name: `Mistake ${id}`,
  isDefault: false,
  retired,
  mergedIntoId: null,
  tradeCount: 0,
});

describe('tradeMistakeChoiceSchema', () => {
  it('accepts a cost with 4 decimals when the member types one', () => {
    expect(tradeMistakeChoiceSchema.safeParse({ mistakeId: 'm1', costR: '1.2345' }).success).toBe(true);
    expect(tradeMistakeChoiceSchema.safeParse({ mistakeId: 'm1', costR: '100' }).success).toBe(true);
    expect(tradeMistakeChoiceSchema.safeParse({ mistakeId: 'm1', costR: '' }).success).toBe(true);
  });

  it('rejects a cost when it has 5 decimals, is above 100 or is negative', () => {
    for (const costR of ['1.23456', '100.5', '-1', '1,5', 'abc']) {
      expect(tradeMistakeChoiceSchema.safeParse({ mistakeId: 'm1', costR }).success).toBe(false);
    }
  });
});

describe('tradeMistakesSchema', () => {
  it('rejects the list when a mistake repeats or there are more than 20', () => {
    expect(
      tradeMistakesSchema.safeParse([
        { mistakeId: 'm1', costR: '' },
        { mistakeId: 'm1', costR: '1' },
      ]).success,
    ).toBe(false);
    const many = Array.from({ length: 21 }, (_, index) => ({ mistakeId: `m${index}`, costR: '' }));
    expect(tradeMistakesSchema.safeParse(many).success).toBe(false);
    expect(tradeMistakesSchema.safeParse(many.slice(0, 20)).success).toBe(true);
  });
});

describe('mistakeSchema', () => {
  it('trims the name and refuses one shorter than 2 characters', () => {
    expect(mistakeSchema.parse({ group: 'RISK', name: '  Oversized ' }).name).toBe('Oversized');
    expect(mistakeSchema.safeParse({ group: 'RISK', name: ' a ' }).success).toBe(false);
  });
});

describe('request mapping', () => {
  it('sends an empty cost as null and keeps a typed one when the field is saved', () => {
    expect(
      toReplaceRequest([
        { mistakeId: 'm1', costR: '' },
        { mistakeId: 'm2', costR: ' 0.5 ' },
      ]),
    ).toEqual({
      items: [
        { mistakeId: 'm1', costR: null },
        { mistakeId: 'm2', costR: '0.5' },
      ],
    });
  });

  it('turns a stored null cost into an empty input when the field loads', () => {
    const stored: TradeMistake[] = [{ mistakeId: 'm1', group: 'RISK', name: 'Oversized', costR: null, retired: false }];
    expect(toChoices(stored)).toEqual([{ mistakeId: 'm1', costR: '' }]);
  });
});

describe('pickerMistakes', () => {
  it('offers the active mistakes and a retired one only when the trade has it', () => {
    const stored: TradeMistake[] = [{ mistakeId: 'old', group: 'PLAN', name: 'Old', costR: '1', retired: true }];

    const offered = pickerMistakes([mistake('a'), mistake('gone', true)], stored);

    expect(offered.map((item) => item.id)).toEqual(['a', 'old']);
    expect(offered[1]?.retired).toBe(true);
  });
});

describe('mergeTargets', () => {
  it('leaves out the source and the retired mistakes when the merge dialog lists targets', () => {
    const source = mistake('a');

    expect(mergeTargets(source, [source, mistake('b'), mistake('c', true)]).map((item) => item.id)).toEqual(['b']);
  });
});
