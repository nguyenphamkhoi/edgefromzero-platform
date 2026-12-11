import { formatInZone, fromWallTime, toWallTime } from './zonedTime';

describe('zonedTime', () => {
  it('reads the clock of another zone when given an instant', () => {
    const wall = toWallTime(new Date('2026-12-11T20:30:00Z'), 'Asia/Ho_Chi_Minh');
    expect([wall.getFullYear(), wall.getMonth(), wall.getDate(), wall.getHours(), wall.getMinutes()]).toEqual([
      2026, 11, 12, 3, 30,
    ]);
  });

  it('finds the instant of a wall time when the zone is ahead of or behind UTC', () => {
    expect(fromWallTime(new Date(2026, 11, 12, 3, 30), 'Asia/Ho_Chi_Minh').toISOString()).toBe(
      '2026-12-11T20:30:00.000Z',
    );
    expect(fromWallTime(new Date(2026, 6, 1, 9, 0), 'America/New_York').toISOString()).toBe('2026-07-01T13:00:00.000Z');
    expect(fromWallTime(new Date(2026, 0, 1, 9, 0), 'America/New_York').toISOString()).toBe('2026-01-01T14:00:00.000Z');
  });

  it('round-trips a wall time when daylight saving time starts that week', () => {
    const instant = new Date('2026-03-29T09:15:00Z');
    expect(fromWallTime(toWallTime(instant, 'Europe/Berlin'), 'Europe/Berlin').toISOString()).toBe(
      instant.toISOString(),
    );
  });

  it('formats in the given zone when one is given', () => {
    const shown = formatInZone('2026-12-11T20:30:00Z', 'UTC');
    expect(shown).toMatch(/(8|20):30/);
    expect(formatInZone('2026-12-11T20:30:00Z')).toBe(
      new Date('2026-12-11T20:30:00Z').toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' }),
    );
  });
});
