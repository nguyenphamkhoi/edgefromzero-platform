import { STALE_AFTER_MS, type DashboardJobStatus } from './types';

export type JobTone = 'ok' | 'failed' | 'unknown' | 'stale';

/** The colour of a backup or restore test: its result, or `stale` when its time is older than 26 hours at `now`. */
export function jobTone(job: DashboardJobStatus, now: number): JobTone {
  if (job.status === 'unknown') return 'unknown';
  if (job.at && now - new Date(job.at).getTime() > STALE_AFTER_MS) return 'stale';
  return job.status;
}
