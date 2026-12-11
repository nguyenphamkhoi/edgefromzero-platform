import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type {
  CreateMistakeRequest,
  MergeResult,
  Mistake,
  ReplaceTradeMistakesRequest,
  TradeMistake,
  UpdateMistakeRequest,
} from './types';

export const mistakesKeys = {
  all: ['journal', 'mistakes'] as const,
  list: (includeRetired: boolean) => [...mistakesKeys.all, 'list', { includeRetired }] as const,
  ofTrade: (tradeId: string) => [...mistakesKeys.all, 'trade', tradeId] as const,
};

const base = '/api/v1/journal/mistakes';
const ofTrade = (tradeId: string) => `/api/v1/journal/trades/${tradeId}/mistakes`;

/**
 * `GET /api/v1/journal/mistakes` (`listMyMistakes`): by group, then name, with trade counts; the first read copies the
 * default list. `includeRetired` adds the retired (and merged) ones.
 */
export function useMistakes(includeRetired: boolean) {
  return useQuery({
    queryKey: mistakesKeys.list(includeRetired),
    queryFn: async (): Promise<Mistake[]> =>
      (await apiClient.get<Mistake[]>(base, { params: { includeRetired } })).data,
  });
}

function useChanged() {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: mistakesKeys.all });
}

/** `POST …/mistakes` (`createMistake`). Errors: `400 VALIDATION_FAILED`, `409 MISTAKE_NAME_TAKEN`, `409 MISTAKE_LIMIT_REACHED`. */
export function useCreateMistake() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: CreateMistakeRequest): Promise<Mistake> =>
      (await apiClient.post<Mistake>(base, request)).data,
    onSuccess: changed,
  });
}

/**
 * `PUT …/mistakes/{id}` (`updateMistake`): rename, regroup, retire or reactivate. Errors: `404 MISTAKE_NOT_FOUND`,
 * `409 MISTAKE_NAME_TAKEN`, `409 MISTAKE_MERGED` (a merged Mistake stays retired).
 */
export function useUpdateMistake() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async ({ id, request }: { id: string; request: UpdateMistakeRequest }): Promise<Mistake> =>
      (await apiClient.put<Mistake>(`${base}/${id}`, request)).data,
    onSuccess: changed,
  });
}

/**
 * `POST …/mistakes/{id}/merge` (`mergeMistake`): the source's Trades move to the target and the source is retired.
 * Errors: `404 MISTAKE_NOT_FOUND`, `409 MISTAKE_MERGE_INVALID`.
 */
export function useMergeMistake() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async ({ id, targetId }: { id: string; targetId: string }): Promise<MergeResult> =>
      (await apiClient.post<MergeResult>(`${base}/${id}/merge`, { targetId })).data,
    onSuccess: changed,
  });
}

/** `GET /api/v1/journal/trades/{id}/mistakes` (`listTradeMistakes`). Errors: `404 TRADE_NOT_FOUND`. */
export function useTradeMistakes(tradeId: string) {
  return useQuery({
    queryKey: mistakesKeys.ofTrade(tradeId),
    queryFn: async (): Promise<TradeMistake[]> => (await apiClient.get<TradeMistake[]>(ofTrade(tradeId))).data,
  });
}

/**
 * `PUT /api/v1/journal/trades/{id}/mistakes` (`replaceTradeMistakes`): the Trade's whole set. Errors: `400`,
 * `404 TRADE_NOT_FOUND`, `404 MISTAKE_NOT_FOUND`, `409 MISTAKE_RETIRED`. Invalidates the trade counts too.
 */
export function useReplaceTradeMistakes(tradeId: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: ReplaceTradeMistakesRequest): Promise<TradeMistake[]> =>
      (await apiClient.put<TradeMistake[]>(ofTrade(tradeId), request)).data,
    onSuccess: changed,
  });
}
