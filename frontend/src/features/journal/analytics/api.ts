import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { TradeFilter } from '../trades/types';
import type { Analytics } from './types';

export const analyticsKeys = {
  all: ['journal', 'analytics'] as const,
  of: (filter: TradeFilter) => [...analyticsKeys.all, { filter }] as const,
};

/**
 * `GET /api/v1/journal/analytics` (`getMyAnalytics`): the figures of the closed Trades of the filter (`accountId` may
 * repeat). Errors: `400 VALIDATION_FAILED`, `400 ANALYTICS_TOO_MANY_TRADES` (more than 20 000 closed Trades).
 */
export function useAnalytics(filter: TradeFilter) {
  return useQuery({
    queryKey: analyticsKeys.of(filter),
    queryFn: async (): Promise<Analytics> =>
      (await apiClient.get<Analytics>('/api/v1/journal/analytics', { params: filter })).data,
    placeholderData: keepPreviousData,
  });
}
