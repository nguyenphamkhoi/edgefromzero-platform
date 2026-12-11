import type { components } from '../../../shared/types/api';

export type Dashboard = components['schemas']['DashboardView'];
export type DashboardEmail = components['schemas']['DashboardEmail'];
export type DashboardDeadLetterCount = components['schemas']['DashboardDeadLetterCount'];
export type DashboardJobStatus = components['schemas']['DashboardJobStatus'];

/** A backup or restore test older than this is shown amber (stale), whatever its result. */
export const STALE_AFTER_MS = 26 * 60 * 60 * 1000;
