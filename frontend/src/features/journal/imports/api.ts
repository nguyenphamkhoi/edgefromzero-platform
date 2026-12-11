import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { tradesKeys } from '../trades/api';
import type { ImportBatchPage, ImportDetail, ImportResult, UndoResult } from './types';

export const importsKeys = {
  all: ['journal', 'imports'] as const,
  list: (page: number, size: number) => [...importsKeys.all, 'list', { page, size }] as const,
  detail: (id: string) => [...importsKeys.all, 'detail', id] as const,
};

const base = '/api/v1/journal/imports';

/** What the import endpoint takes: the account, the file, and whether to write and to accept another login. */
export interface ImportReportRequest {
  accountId: string;
  file: File;
  dryRun: boolean;
  confirmAccount: boolean;
}

/**
 * `POST /api/v1/journal/accounts/{id}/imports` (`importTradeReport`): multipart `file`; `dryRun=true` answers `200`
 * and writes nothing, `dryRun=false` answers `201` with the batch. Errors: `400 VALIDATION_FAILED`,
 * `IMPORT_FILE_TOO_LARGE`, `IMPORT_FORMAT_UNKNOWN`, `IMPORT_LAYOUT_UNKNOWN` (detail names the missing column),
 * `404 TRADING_ACCOUNT_NOT_FOUND`, `409 ACCOUNT_ARCHIVED`, `IMPORT_ACCOUNT_MISMATCH`.
 */
export function useImportReport() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ accountId, file, dryRun, confirmAccount }: ImportReportRequest): Promise<ImportResult> => {
      const body = new FormData();
      body.append('file', file);
      return (
        await apiClient.post<ImportResult>(`/api/v1/journal/accounts/${accountId}/imports`, body, {
          params: { dryRun, confirmAccount },
        })
      ).data;
    },
    onSuccess: (_result, request) => {
      if (request.dryRun) return Promise.resolve();
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: importsKeys.all }),
        queryClient.invalidateQueries({ queryKey: tradesKeys.all }),
      ]);
    },
  });
}

/** `GET /api/v1/journal/imports` (`listMyImports`): the member's import batches, newest first. */
export function useImports(page: number, size: number) {
  return useQuery({
    queryKey: importsKeys.list(page, size),
    queryFn: async (): Promise<ImportBatchPage> =>
      (await apiClient.get<ImportBatchPage>(base, { params: { page, size } })).data,
    placeholderData: keepPreviousData,
  });
}

/**
 * `GET …/imports/{id}` (`getMyImport`): the batch, its report and how many created trades now have notes; loaded only
 * when `id` is set. Errors: `404 IMPORT_NOT_FOUND`.
 */
export function useImport(id: string | null) {
  return useQuery({
    queryKey: importsKeys.detail(id ?? ''),
    queryFn: async (): Promise<ImportDetail> => (await apiClient.get<ImportDetail>(`${base}/${id}`)).data,
    enabled: id !== null,
  });
}

/** `POST …/imports/{id}/undo` (`undoImport`). Errors: `404 IMPORT_NOT_FOUND`, `409 IMPORT_ALREADY_UNDONE`. */
export function useUndoImport() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (id: string): Promise<UndoResult> =>
      (await apiClient.post<UndoResult>(`${base}/${id}/undo`)).data,
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: importsKeys.all }),
        queryClient.invalidateQueries({ queryKey: tradesKeys.all }),
      ]),
  });
}
