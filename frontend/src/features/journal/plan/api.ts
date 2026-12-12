import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { tradesKeys } from '../trades/api';
import type { SaveTradePlanRequest, TradePlan } from './types';

export const planKeys = {
  all: ['journal', 'plans'] as const,
  detail: (tradeId: string) => [...planKeys.all, tradeId] as const,
};

const url = (tradeId: string) => `/api/v1/journal/trades/${tradeId}/plan`;

/** `GET …/trades/{id}/plan` (`getTradePlan`). Errors: `404 TRADE_NOT_FOUND`. */
export function useTradePlan(tradeId: string) {
  return useQuery({
    queryKey: planKeys.detail(tradeId),
    queryFn: async (): Promise<TradePlan> => (await apiClient.get<TradePlan>(url(tradeId))).data,
  });
}

/**
 * `PUT …/trades/{id}/plan` (`saveTradePlan`): the whole Plan; its Setup becomes the Trade's, so the Trade is read again.
 * Errors: `400 VALIDATION_FAILED`, `404 TRADE_NOT_FOUND`, `SETUP_NOT_FOUND`, `409 SETUP_RETIRED`.
 */
export function useSaveTradePlan(tradeId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: SaveTradePlanRequest): Promise<TradePlan> =>
      (await apiClient.put<TradePlan>(url(tradeId), request)).data,
    onSuccess: (plan) => {
      queryClient.setQueryData(planKeys.detail(tradeId), plan);
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: tradesKeys.detail(tradeId) }),
        queryClient.invalidateQueries({ queryKey: [...tradesKeys.all, 'list'] }),
      ]);
    },
  });
}
