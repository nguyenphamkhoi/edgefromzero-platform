/**
 * Times in a member's profile time zone (an IANA name) with `Intl` only. A date picker works in the browser's zone, so a
 * "wall time" here is a `Date` whose local fields (year to minute) are the clock reading in the other zone.
 */

type Fields = [year: number, month: number, day: number, hour: number, minute: number, second: number];

function zoneFields(instant: Date, timeZone: string): Fields {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone,
    hourCycle: 'h23',
    year: 'numeric',
    month: 'numeric',
    day: 'numeric',
    hour: 'numeric',
    minute: 'numeric',
    second: 'numeric',
  }).formatToParts(instant);
  const value = (type: Intl.DateTimeFormatPartTypes) => Number(parts.find((part) => part.type === type)?.value ?? 0);
  return [value('year'), value('month') - 1, value('day'), value('hour'), value('minute'), value('second')];
}

/** How far the zone's clock is ahead of UTC at this instant, in milliseconds. */
function offset(instant: Date, timeZone: string): number {
  const [year, month, day, hour, minute, second] = zoneFields(instant, timeZone);
  const asUtc = Date.UTC(year, month, day, hour, minute, second);
  return asUtc - Math.floor(instant.getTime() / 1000) * 1000;
}

/** The clock reading in `timeZone` at `instant`, as a browser-local `Date` with those fields. */
export function toWallTime(instant: Date, timeZone: string): Date {
  const [year, month, day, hour, minute, second] = zoneFields(instant, timeZone);
  return new Date(year, month, day, hour, minute, second);
}

/** The instant at which `timeZone`'s clock reads the local fields of `wall` (the later one in a repeated hour). */
export function fromWallTime(wall: Date, timeZone: string): Date {
  const asUtc = Date.UTC(
    wall.getFullYear(),
    wall.getMonth(),
    wall.getDate(),
    wall.getHours(),
    wall.getMinutes(),
    wall.getSeconds(),
  );
  const first = asUtc - offset(new Date(asUtc), timeZone);
  return new Date(asUtc - offset(new Date(first), timeZone));
}

/** A time shown as a date and a time in `timeZone`, or in the browser's zone when none is given. */
export function formatInZone(iso: string, timeZone?: string): string {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short', timeZone });
}
