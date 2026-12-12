import { jobTone } from './jobStatus';

const now = Date.parse('2026-12-11T12:00:00Z');

describe('jobTone', () => {
  it('returns the result when the run is recent', () => {
    expect(jobTone({ status: 'ok', at: '2026-12-11T03:00:00Z', detail: null }, now)).toBe('ok');
    expect(jobTone({ status: 'failed', at: '2026-12-11T03:00:00Z', detail: 'disk full' }, now)).toBe('failed');
  });

  it('returns stale when the run is older than 26 hours', () => {
    expect(jobTone({ status: 'ok', at: '2026-12-10T09:59:59Z', detail: null }, now)).toBe('stale');
    expect(jobTone({ status: 'failed', at: '2026-12-09T00:00:00Z', detail: null }, now)).toBe('stale');
  });

  it('keeps the result when the run is exactly 26 hours old', () => {
    expect(jobTone({ status: 'ok', at: '2026-12-10T10:00:00Z', detail: null }, now)).toBe('ok');
  });

  it('returns unknown when the status file could not be read', () => {
    expect(jobTone({ status: 'unknown', at: null, detail: null }, now)).toBe('unknown');
  });
});
