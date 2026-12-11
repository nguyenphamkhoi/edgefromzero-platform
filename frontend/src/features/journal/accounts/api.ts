import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import { instrumentsKeys } from '../instruments/api';
import type {
  ArchivedFilter,
  CreateTradingAccountRequest,
  TradingAccount,
  TradingAccountPage,
  UpdateTradingAccountRequest,
} from './types';

export const accountsKeys = {
  all: ['journal', 'accounts'] as const,
  list: (archived: ArchivedFilter, page: number, size: number) =>
    [...accountsKeys.all, 'list', { archived, page, size }] as const,
};

const base = '/api/v1/journal/accounts';

/** `GET /api/v1/journal/accounts` (`listMyTradingAccounts`), by name; needs `JOURNAL_USE`. */
export function useTradingAccounts(archived: ArchivedFilter, page: number, size: number) {
  return useQuery({
    queryKey: accountsKeys.list(archived, page, size),
    queryFn: async (): Promise<TradingAccountPage> =>
      (await apiClient.get<TradingAccountPage>(base, { params: { archived, page, size } })).data,
    placeholderData: keepPreviousData,
  });
}

/** After a change every account list is stale; the first account also fills the Instrument list (decision 6). */
function useChanged() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: accountsKeys.all }),
      queryClient.invalidateQueries({ queryKey: instrumentsKeys.all }),
    ]);
}

/** `POST …/accounts` (`createTradingAccount`). Errors: `400 VALIDATION_FAILED`, `409 ACCOUNT_NAME_TAKEN`. */
export function useCreateTradingAccount() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: CreateTradingAccountRequest): Promise<TradingAccount> =>
      (await apiClient.post<TradingAccount>(base, request)).data,
    onSuccess: changed,
  });
}

/**
 * `PUT …/accounts/{id}` (`updateTradingAccount`) with every field, `archived` and the loaded `version`. Errors:
 * `404 TRADING_ACCOUNT_NOT_FOUND`, `409 ACCOUNT_NAME_TAKEN`, `409 CONFLICT` (stale version).
 */
export function useUpdateTradingAccount() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async ({
      id,
      request,
    }: {
      id: string;
      request: UpdateTradingAccountRequest;
    }): Promise<TradingAccount> => (await apiClient.put<TradingAccount>(`${base}/${id}`, request)).data,
    onSuccess: changed,
  });
}

/** `DELETE …/accounts/{id}` (`deleteTradingAccount`). Errors: `404 TRADING_ACCOUNT_NOT_FOUND`, `409 ACCOUNT_IN_USE`. */
export function useDeleteTradingAccount() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (id: string): Promise<void> => {
      await apiClient.delete(`${base}/${id}`);
    },
    onSuccess: changed,
  });
}
