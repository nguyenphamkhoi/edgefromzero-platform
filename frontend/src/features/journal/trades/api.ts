import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { useMyProfile } from '../../profile/api';
import type {
  CreateTradeRequest,
  OpenTradeRequest,
  ReplaceTradeExitsRequest,
  SetupPage,
  Trade,
  TradeFilter,
  TradePage,
  UpdateTradeRequest,
} from './types';

export const tradesKeys = {
  all: ['journal', 'trades'] as const,
  list: (filter: TradeFilter, page: number, size: number) =>
    [...tradesKeys.all, 'list', { filter, page, size }] as const,
  detail: (id: string) => [...tradesKeys.all, 'detail', id] as const,
  setups: () => ['journal', 'setups', 'trade-picker'] as const,
};

const base = '/api/v1/journal/trades';

/** `GET /api/v1/journal/trades` (`listMyTrades`): the member's Trades of the filter, newest entry first. */
export function useTrades(filter: TradeFilter, page: number, size: number) {
  return useQuery({
    queryKey: tradesKeys.list(filter, page, size),
    queryFn: async (): Promise<TradePage> =>
      (await apiClient.get<TradePage>(base, { params: { ...filter, page, size } })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET …/trades/{id}` (`getMyTrade`). Errors: `404 TRADE_NOT_FOUND`. */
export function useTrade(id: string) {
  return useQuery({
    queryKey: tradesKeys.detail(id),
    queryFn: async (): Promise<Trade> => (await apiClient.get<Trade>(`${base}/${id}`)).data,
  });
}

/**
 * The profile's time zone, in which Trade times are entered and shown; `loading` until the profile has loaded (a form
 * waits for it), the browser's zone if the profile cannot be read.
 */
export function useTimeZone(): { timeZone: string; loading: boolean } {
  const profile = useMyProfile();
  return {
    timeZone: profile.data?.timeZone ?? Intl.DateTimeFormat().resolvedOptions().timeZone,
    loading: profile.isPending,
  };
}

/** The active Setups for the Setup picker (`listMySetups`, `active=true`, the first 100 by name). */
export function useActiveSetups() {
  return useQuery({
    queryKey: tradesKeys.setups(),
    queryFn: async (): Promise<SetupPage> =>
      (await apiClient.get<SetupPage>('/api/v1/journal/setups', { params: { active: 'true', page: 0, size: 100 } }))
        .data,
  });
}

/** After a change the lists are stale and the Trade's page shows the answer. */
function useChanged() {
  const queryClient = useQueryClient();
  return (trade?: Trade) => {
    if (trade) queryClient.setQueryData(tradesKeys.detail(trade.id), trade);
    return queryClient.invalidateQueries({ queryKey: [...tradesKeys.all, 'list'] });
  };
}

/**
 * `POST …/trades` (`createTrade`). Errors: `400 VALIDATION_FAILED`, `404 TRADING_ACCOUNT_NOT_FOUND`,
 * `INSTRUMENT_NOT_FOUND`, `SETUP_NOT_FOUND`, `409 ACCOUNT_ARCHIVED`, `SETUP_RETIRED`, `TRADE_EXITS_INVALID`.
 */
export function useCreateTrade() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: CreateTradeRequest): Promise<Trade> =>
      (await apiClient.post<Trade>(base, request)).data,
    onSuccess: changed,
  });
}

/** `PUT …/trades/{id}` (`updateTrade`) with the loaded `version`. Errors: `409 CONFLICT`, `SETUP_RETIRED`, … */
export function useUpdateTrade(id: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: UpdateTradeRequest): Promise<Trade> =>
      (await apiClient.put<Trade>(`${base}/${id}`, request)).data,
    onSuccess: changed,
  });
}

/** `POST …/trades/{id}/open` (`openTrade`). Errors: `409 TRADE_TRANSITION_INVALID`, `409 CONFLICT`. */
export function useOpenTrade(id: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: OpenTradeRequest): Promise<Trade> =>
      (await apiClient.post<Trade>(`${base}/${id}/open`, request)).data,
    onSuccess: changed,
  });
}

/**
 * `PUT …/trades/{id}/exits` (`replaceTradeExits`): the whole list; the status follows from the sizes. Errors:
 * `409 TRADE_EXITS_INVALID`, `TRADE_TRANSITION_INVALID`, `CONFLICT`.
 */
export function useReplaceTradeExits(id: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: ReplaceTradeExitsRequest): Promise<Trade> =>
      (await apiClient.put<Trade>(`${base}/${id}/exits`, request)).data,
    onSuccess: changed,
  });
}

/** `POST …/trades/{id}/cancel` (`cancelTrade`). Errors: `409 TRADE_TRANSITION_INVALID`. */
export function useCancelTrade(id: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (version: number): Promise<Trade> =>
      (await apiClient.post<Trade>(`${base}/${id}/cancel`, { version })).data,
    onSuccess: changed,
  });
}

/** `DELETE …/trades/{id}` (`deleteTrade`), with its exits and tags. Errors: `404 TRADE_NOT_FOUND`. */
export function useDeleteTrade(id: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<void> => {
      await apiClient.delete(`${base}/${id}`);
    },
    onSuccess: () => {
      queryClient.removeQueries({ queryKey: tradesKeys.detail(id) });
      return queryClient.invalidateQueries({ queryKey: [...tradesKeys.all, 'list'] });
    },
  });
}
