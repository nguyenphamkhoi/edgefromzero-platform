import type { components } from '../../../shared/types/api';

/** A Setup as its owner sees it (`listMySetups`): rules and confluences in the order the owner set. */
export type Setup = components['schemas']['SetupView'];
export type SetupPage = components['schemas']['SetupPage'];
export type CreateSetupRequest = components['schemas']['CreateSetupRequest'];
export type UpdateSetupRequest = components['schemas']['UpdateSetupRequest'];
export type Timeframe = Setup['timeframes'][number];

/** The `active` query value of the list: the active Setups (default), the retired ones, or every Setup. */
export type ActiveFilter = 'true' | 'false' | 'all';

/** Every timeframe, shortest first, as the API orders them. */
export const TIMEFRAMES: readonly Timeframe[] = ['M1', 'M5', 'M15', 'M30', 'H1', 'H4', 'D1', 'W1', 'MN1'];
