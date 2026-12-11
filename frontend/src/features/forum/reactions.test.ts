import { reactions } from './testData';
import { threadPeriod, toggled } from './reactions';

describe('toggled', () => {
  it('adds the kind and raises its count when the caller does not hold it', () => {
    const next = toggled(reactions({ heart: 2, laugh: 1 }, ['laugh']), 'heart');

    expect(next.counts).toEqual({ thumbs_up: 0, heart: 3, target: 0, bulb: 0, laugh: 1 });
    expect(next.mine).toEqual(['heart', 'laugh']);
  });

  it('takes the kind back and lowers its count when the caller holds it', () => {
    const next = toggled(reactions({ thumbs_up: 4 }, ['thumbs_up', 'bulb']), 'thumbs_up');

    expect(next.counts.thumbs_up).toBe(3);
    expect(next.mine).toEqual(['bulb']);
  });
});

describe('threadPeriod', () => {
  it('reads one of the four periods and falls back to week when the value is unknown or missing', () => {
    expect(threadPeriod('month')).toBe('month');
    expect(threadPeriod('all')).toBe('all');
    expect(threadPeriod('decade')).toBe('week');
    expect(threadPeriod(null)).toBe('week');
  });
});
