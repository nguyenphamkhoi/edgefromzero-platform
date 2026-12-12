import { relativeTime } from './relativeTime';

const NOW = new Date('2026-12-12T12:00:00Z');

describe('relativeTime', () => {
  it('says just now when less than a minute passed', () => {
    expect(relativeTime('2026-12-12T11:59:31Z', NOW)).toBe('just now');
  });

  it('counts in the largest whole unit when time passed', () => {
    expect(relativeTime('2026-12-12T11:55:00Z', NOW)).toBe('5 minutes ago');
    expect(relativeTime('2026-12-12T09:00:00Z', NOW)).toBe('3 hours ago');
    expect(relativeTime('2026-12-11T12:00:00Z', NOW)).toBe('yesterday');
    expect(relativeTime('2026-11-20T12:00:00Z', NOW)).toBe('3 weeks ago');
    expect(relativeTime('2025-11-01T12:00:00Z', NOW)).toBe('last year');
  });

  it('counts forward when the time is ahead', () => {
    expect(relativeTime('2026-12-12T14:00:00Z', NOW)).toBe('in 2 hours');
  });
});
