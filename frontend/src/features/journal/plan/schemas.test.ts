import {
  emptyPlan,
  isEmptyPlan,
  planErrorsOf,
  planFieldOf,
  toPlanFields,
  toSaveRequest,
  withoutRepeats,
} from './schemas';

describe('planSchema', () => {
  it('asks for the intensity when an emotion is chosen without one', () => {
    const errors = planErrorsOf({ ...emptyPlan(), emotionsBefore: ['ANXIOUS'] });

    expect(errors.emotionBeforeIntensity).toBe('Choose how strong the feeling was, from 1 to 5.');
  });

  it('accepts an empty plan when nothing is written', () => {
    expect(planErrorsOf(emptyPlan())).toEqual({});
  });

  it('rejects a text when it is longer than 2000 characters', () => {
    const errors = planErrorsOf({ ...emptyPlan(), thesis: 'x'.repeat(2001) });

    expect(errors.thesis).toBe('The thesis is at most 2000 characters.');
  });

  it('rejects the confluences when there are more than 20', () => {
    const confluences = Array.from({ length: 21 }, (_, i) => `Confluence ${i}`);

    expect(planErrorsOf({ ...emptyPlan(), confluences }).confluences).toBe('Choose at most 20 confluences.');
  });
});

describe('withoutRepeats', () => {
  it('keeps the first spelling when a confluence repeats in another case', () => {
    expect(withoutRepeats(['London open', ' london OPEN ', '', 'Fib 61.8'])).toEqual(['London open', 'Fib 61.8']);
  });
});

describe('toPlanFields', () => {
  it('sends blank texts as null and drops the intensity when no emotion is chosen', () => {
    const fields = toPlanFields({
      ...emptyPlan(),
      thesis: '  Range break  ',
      rationale: '   ',
      emotionBeforeIntensity: 3,
    });

    expect(fields.thesis).toBe('Range break');
    expect(fields.rationale).toBeNull();
    expect(fields.emotionBeforeIntensity).toBeNull();
  });

  it('keeps the intensity when an emotion is chosen', () => {
    const fields = toPlanFields({ ...emptyPlan(), emotionsBefore: ['CALM'], emotionBeforeIntensity: 2 });

    expect(fields.emotionsBefore).toEqual(['CALM']);
    expect(fields.emotionBeforeIntensity).toBe(2);
  });
});

describe('toSaveRequest', () => {
  it('sends no setup when the setup is empty', () => {
    expect(toSaveRequest(emptyPlan(), '').setupId).toBeNull();
    expect(toSaveRequest(emptyPlan(), 's1').setupId).toBe('s1');
  });
});

describe('isEmptyPlan', () => {
  it('is true only when nothing of the plan is written', () => {
    expect(isEmptyPlan(emptyPlan())).toBe(true);
    expect(isEmptyPlan({ ...emptyPlan(), confidence: 4 })).toBe(false);
  });
});

describe('planFieldOf', () => {
  it('maps the API field names to the form fields when they are nested or prefixed', () => {
    expect(planFieldOf('plan.thesis')).toBe('thesis');
    expect(planFieldOf('confluences[2]')).toBe('confluences');
    expect(planFieldOf('setupId')).toBeUndefined();
  });
});
