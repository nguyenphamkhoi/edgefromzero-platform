import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback, useSyncExternalStore } from 'react';
import { apiClient } from '../../../shared/api/client';
import { ApiError } from '../../../shared/api/ApiError';
import type {
  AddTradeImageLinkRequest,
  ChartReaderStatus,
  ChartReading,
  ImageStage,
  JournalStorage,
  TradeImage,
  UpdateTradeImageRequest,
} from './types';

export const imagesKeys = {
  all: ['journal', 'images'] as const,
  trade: (tradeId: string) => [...imagesKeys.all, 'trade', tradeId] as const,
  content: (id: string) => [...imagesKeys.all, 'content', id] as const,
  storage: () => [...imagesKeys.all, 'storage'] as const,
  chartReader: () => [...imagesKeys.all, 'chart-reader'] as const,
};

/** `GET …/trades/{id}/images` (`listTradeImages`): by stage, then time added. Errors: `404 TRADE_NOT_FOUND`. */
export function useTradeImages(tradeId: string) {
  return useQuery({
    queryKey: imagesKeys.trade(tradeId),
    queryFn: async (): Promise<TradeImage[]> =>
      (await apiClient.get<TradeImage[]>(`/api/v1/journal/trades/${tradeId}/images`)).data,
  });
}

/** `GET /api/v1/journal/storage` (`getJournalStorage`): the bytes used and the quota. */
export function useJournalStorage() {
  return useQuery({
    queryKey: imagesKeys.storage(),
    queryFn: async (): Promise<JournalStorage> => (await apiClient.get<JournalStorage>('/api/v1/journal/storage')).data,
  });
}

/** Object URLs of loaded image blobs, shared by the components that show the same blob and revoked by the last. */
const objectUrls = new Map<Blob, { url: string; users: number }>();

function useObjectUrl(blob: Blob | undefined): string | null {
  const subscribe = useCallback(
    (changed: () => void) => {
      if (!blob) return () => undefined;
      const entry = objectUrls.get(blob) ?? { url: URL.createObjectURL(blob), users: 0 };
      entry.users += 1;
      objectUrls.set(blob, entry);
      changed();
      return () => {
        entry.users -= 1;
        if (entry.users === 0) {
          objectUrls.delete(blob);
          URL.revokeObjectURL(entry.url);
        }
      };
    },
    [blob],
  );
  return useSyncExternalStore(subscribe, () => (blob ? (objectUrls.get(blob)?.url ?? null) : null));
}

/**
 * A private image file as an object URL (decision 19): the bytes are loaded through the API client, which carries the
 * bearer token an `<img src>` cannot; the URL is revoked when the last component showing it unmounts.
 */
export function useJournalImage(image: Pick<TradeImage, 'id' | 'contentPath'>) {
  const path = image.contentPath;
  const query = useQuery({
    queryKey: imagesKeys.content(image.id),
    queryFn: async (): Promise<Blob> => (await apiClient.get<Blob>(path ?? '', { responseType: 'blob' })).data,
    enabled: !!path,
    staleTime: Infinity,
  });
  return { url: useObjectUrl(query.data), isError: query.isError };
}

/** After a change the Trade's list and the usage meter are stale. */
function useChanged(tradeId: string) {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: imagesKeys.trade(tradeId) }),
      queryClient.invalidateQueries({ queryKey: imagesKeys.storage() }),
    ]);
}

export interface UploadTradeImage {
  file: Blob;
  stage: ImageStage;
  caption: string | null;
}

/**
 * `POST …/trades/{id}/images` (`uploadTradeImage`), multipart; the stage and caption travel in the form, not the URL.
 * Errors: `400 IMAGE_INVALID`, `413 IMAGE_TOO_LARGE`, `409 QUOTA_EXCEEDED`, `409 TRADE_IMAGE_LIMIT`.
 */
export function useUploadTradeImage(tradeId: string) {
  const changed = useChanged(tradeId);
  return useMutation({
    mutationFn: async ({ file, stage, caption }: UploadTradeImage): Promise<TradeImage> => {
      const form = new FormData();
      form.append('file', file, file instanceof File ? file.name : 'screenshot.png');
      form.append('stage', stage);
      if (caption) form.append('caption', caption);
      return (await apiClient.post<TradeImage>(`/api/v1/journal/trades/${tradeId}/images`, form)).data;
    },
    onSuccess: changed,
  });
}

/** `POST …/trades/{id}/image-links` (`addTradeImageLink`). Errors: `400 TRADINGVIEW_LINK_INVALID`, `409 TRADE_IMAGE_LIMIT`. */
export function useAddTradeImageLink(tradeId: string) {
  const changed = useChanged(tradeId);
  return useMutation({
    mutationFn: async (request: AddTradeImageLinkRequest): Promise<TradeImage> =>
      (await apiClient.post<TradeImage>(`/api/v1/journal/trades/${tradeId}/image-links`, request)).data,
    onSuccess: changed,
  });
}

/** `PUT /api/v1/journal/images/{id}` (`updateTradeImage`): stage and caption. Errors: `404 IMAGE_NOT_FOUND`. */
export function useUpdateTradeImage(tradeId: string) {
  const changed = useChanged(tradeId);
  return useMutation({
    mutationFn: async ({ id, request }: { id: string; request: UpdateTradeImageRequest }): Promise<TradeImage> =>
      (await apiClient.put<TradeImage>(`/api/v1/journal/images/${id}`, request)).data,
    onSuccess: changed,
  });
}

/** `DELETE /api/v1/journal/images/{id}` (`deleteTradeImage`). Errors: `404 IMAGE_NOT_FOUND`. */
export function useDeleteTradeImage(tradeId: string) {
  const queryClient = useQueryClient();
  const changed = useChanged(tradeId);
  return useMutation({
    mutationFn: async (id: string): Promise<void> => {
      await apiClient.delete(`/api/v1/journal/images/${id}`);
    },
    onSuccess: (_data, id) => {
      queryClient.removeQueries({ queryKey: imagesKeys.content(id) });
      return changed();
    },
  });
}

/** `GET /api/v1/journal/chart-reader` (`getChartReaderStatus`, JRN-07): whether "Read from image" can work here. */
export function useChartReaderStatus() {
  return useQuery({
    queryKey: imagesKeys.chartReader(),
    queryFn: async (): Promise<ChartReaderStatus> =>
      (await apiClient.get<ChartReaderStatus>('/api/v1/journal/chart-reader')).data,
    staleTime: 5 * 60 * 1000,
  });
}

/**
 * `POST /api/v1/journal/images/{id}/reading` (`readTradeImage`, JRN-07): the values read from a screenshot; nothing is
 * stored. Errors: `404 IMAGE_NOT_FOUND`, `409 CHART_READER_UNAVAILABLE` (the status is read again),
 * `409 IMAGE_NOT_READABLE`, `429 CHART_READER_BUSY`.
 */
export function useReadTradeImage() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (id: string): Promise<ChartReading> =>
      (await apiClient.post<ChartReading>(`/api/v1/journal/images/${id}/reading`)).data,
    onError: (error) => {
      if (error instanceof ApiError && error.code === 'CHART_READER_UNAVAILABLE') {
        return queryClient.invalidateQueries({ queryKey: imagesKeys.chartReader() });
      }
      return undefined;
    },
  });
}
