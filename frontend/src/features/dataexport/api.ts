import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { DataExportRow, DownloadExportRequest, ExportFile, ExportRequested } from './types';

export const exportKeys = {
  all: ['data-export'] as const,
  mine: () => [...exportKeys.all, 'mine'] as const,
  download: () => [...exportKeys.all, 'download'] as const,
};

const POLL_MS = 5000;

/** `GET /api/v1/me/exports`: the member's own requests, newest first (at most ten). Polls while one is being built. */
export function useMyExports() {
  return useQuery({
    queryKey: exportKeys.mine(),
    queryFn: async (): Promise<DataExportRow[]> => {
      const rows = (await apiClient.get<DataExportRow[]>('/api/v1/me/exports')).data;
      // A ready export whose time ran out is expired, even before the clean-up job marks the row.
      const now = Date.now();
      return rows.map((row) =>
        row.status === 'READY' && row.expiresAt && new Date(row.expiresAt).getTime() <= now
          ? { ...row, status: 'EXPIRED' as const }
          : row,
      );
    },
    refetchInterval: (query) => (query.state.data?.some((row) => row.status === 'REQUESTED') ? POLL_MS : false),
  });
}

/** `POST /api/v1/me/exports` answers 202 with the new row; `409 EXPORT_TOO_SOON` inside the 24 hours. */
export function useRequestExport() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<ExportRequested> =>
      (await apiClient.post<ExportRequested>('/api/v1/me/exports')).data,
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: exportKeys.mine() }),
  });
}

function isArrayBuffer(value: unknown): value is ArrayBuffer {
  return Object.prototype.toString.call(value) === '[object ArrayBuffer]';
}

/** A failed download answers with a JSON problem; the bytes of a 200 stay as they are. */
export function decodeProblem(data: unknown, _headers: unknown, status?: number): unknown {
  if (status !== undefined && status >= 400 && isArrayBuffer(data)) {
    try {
      return JSON.parse(new TextDecoder().decode(data)) as unknown;
    } catch {
      return {};
    }
  }
  return data;
}

const DEFAULT_FILENAME = 'edgefromzero-export.zip';

function filenameOf(disposition: unknown): string {
  const match = typeof disposition === 'string' ? /filename="([^"]+)"/.exec(disposition) : null;
  return match?.[1] ?? DEFAULT_FILENAME;
}

/** `POST /api/v1/public/exports/download`: the emailed single-use token is the authorisation; `400 TOKEN_INVALID` after use. */
export function useDownloadExport() {
  return useMutation({
    mutationKey: exportKeys.download(),
    mutationFn: async (request: DownloadExportRequest): Promise<ExportFile> => {
      const response = await apiClient.post<ArrayBuffer>('/api/v1/public/exports/download', request, {
        responseType: 'arraybuffer',
        transformResponse: decodeProblem,
      });
      return { data: response.data, filename: filenameOf(response.headers['content-disposition']) };
    },
  });
}
