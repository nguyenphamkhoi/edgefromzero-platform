import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { Instrument, InstrumentPage, InstrumentRequest, UpdateInstrumentRequest } from './types';

export const instrumentsKeys = {
  all: ['journal', 'instruments'] as const,
  list: (page: number, size: number) => [...instrumentsKeys.all, 'list', { page, size }] as const,
};

const base = '/api/v1/journal/instruments';

/**
 * `GET /api/v1/journal/instruments` (`listMyInstruments`), by symbol; needs `JOURNAL_USE`. The first read copies the
 * default list into the member's own Instruments.
 */
export function useInstruments(page: number, size: number) {
  return useQuery({
    queryKey: instrumentsKeys.list(page, size),
    queryFn: async (): Promise<InstrumentPage> =>
      (await apiClient.get<InstrumentPage>(base, { params: { page, size } })).data,
    placeholderData: keepPreviousData,
  });
}

function useChanged() {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: instrumentsKeys.all });
}

/** `POST …/instruments` (`createInstrument`). Errors: `400 VALIDATION_FAILED`, `409 INSTRUMENT_SYMBOL_TAKEN`. */
export function useCreateInstrument() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: InstrumentRequest): Promise<Instrument> =>
      (await apiClient.post<Instrument>(base, request)).data,
    onSuccess: changed,
  });
}

/**
 * `PUT …/instruments/{id}` (`updateInstrument`) with the loaded `version`. Errors: `404 INSTRUMENT_NOT_FOUND`,
 * `409 INSTRUMENT_SYMBOL_TAKEN`, `409 CONFLICT` (stale version).
 */
export function useUpdateInstrument(id: string) {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (request: UpdateInstrumentRequest): Promise<Instrument> =>
      (await apiClient.put<Instrument>(`${base}/${id}`, request)).data,
    onSuccess: changed,
  });
}

/** `DELETE …/instruments/{id}` (`deleteInstrument`). Errors: `404 INSTRUMENT_NOT_FOUND`, `409 INSTRUMENT_IN_USE`. */
export function useDeleteInstrument() {
  const changed = useChanged();
  return useMutation({
    mutationFn: async (id: string): Promise<void> => {
      await apiClient.delete(`${base}/${id}`);
    },
    onSuccess: changed,
  });
}
