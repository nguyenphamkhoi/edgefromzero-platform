import type { TradePlan } from '../plan/types';
import type { TradeReview } from '../review/types';
import { fieldsWithContent, shareSchema, toShareRequest } from './schemas';

describe('share schemas', () => {
  it('lists the texts that have content in the post order when plan and review are given', () => {
    const plan = { thesis: ' ', confluences: ['', 'Open'], htfContext: 'H4 up', invalidation: null } as TradePlan;
    const review = { wentWell: 'Patience', lesson: '' } as TradeReview;

    expect(fieldsWithContent(plan, review)).toEqual(['CONFLUENCES', 'HTF_CONTEXT', 'WENT_WELL']);
    expect(fieldsWithContent(undefined, undefined)).toEqual([]);
  });

  it('keeps the post order of fields and the shown order of images when building the request', () => {
    expect(toShareRequest({ fields: ['LESSON', 'THESIS'], imageIds: ['b', 'a'] }, ['a', 'b', 'c'])).toEqual({
      fields: ['THESIS', 'LESSON'],
      imageIds: ['a', 'b'],
    });
  });

  it('refuses more than six screenshots when validating', () => {
    const result = shareSchema.safeParse({ fields: [], imageIds: ['1', '2', '3', '4', '5', '6', '7'] });
    expect(result.success).toBe(false);
  });
});
