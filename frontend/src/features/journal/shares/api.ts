import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { ShareTradeRequest, TradeShare, TradeSharePage, TradeSharePreview } from './types';

export const sharesKeys = {
  all: ['journal', 'shares'] as const,
  list: (page: number, size: number) => [...sharesKeys.all, 'list', { page, size }] as const,
};

const base = '/api/v1/journal';

/**
 * `GET /api/v1/journal/shares` (`listMyShares`): the member's Shared trades, newest first, each with its forum Thread once
 * it exists. `refetchInterval` polls while a new share waits for its Thread. Errors: `400 VALIDATION_FAILED`.
 */
export function useMyShares(page: number, size: number, refetchInterval?: number | false | (() => number | false)) {
  return useQuery({
    queryKey: sharesKeys.list(page, size),
    queryFn: async (): Promise<TradeSharePage> =>
      (await apiClient.get<TradeSharePage>(`${base}/shares`, { params: { page, size } })).data,
    placeholderData: keepPreviousData,
    refetchInterval,
  });
}

/**
 * `POST …/trades/{id}/share-preview` (`previewTradeShare`): the exact post, nothing stored. Errors: `400
 * VALIDATION_FAILED`, `404 TRADE_NOT_FOUND`, `IMAGE_NOT_FOUND`, `409 TRADE_NOT_CLOSED`.
 */
export function usePreviewTradeShare(tradeId: string) {
  return useMutation({
    mutationFn: async (request: ShareTradeRequest): Promise<TradeSharePreview> =>
      (await apiClient.post<TradeSharePreview>(`${base}/trades/${tradeId}/share-preview`, request)).data,
  });
}

/**
 * `POST …/trades/{id}/shares` (`shareTrade`): posts the Trade to "Trade reviews". Errors: the preview's, `403
 * MEMBER_MUTED`, `409 TRADE_ALREADY_SHARED`.
 */
export function useShareTrade(tradeId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: ShareTradeRequest): Promise<TradeShare> =>
      (await apiClient.post<TradeShare>(`${base}/trades/${tradeId}/shares`, request)).data,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: sharesKeys.all }),
  });
}

/**
 * `POST …/shares/{id}/unshare` (`unshareTrade`): hides the Thread and deletes the public images. Errors: `404
 * SHARE_NOT_FOUND`, `409 SHARE_ALREADY_UNSHARED`.
 */
export function useUnshareTrade() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (id: string): Promise<TradeShare> =>
      (await apiClient.post<TradeShare>(`${base}/shares/${id}/unshare`)).data,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: sharesKeys.all }),
  });
}
