import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type {
  DeadLetter,
  DeadLetterDetail,
  DeadLetterPage,
  DeadLetterQuery,
  Delivery,
  DeliveryPage,
  DeliveryQuery,
} from './types';

const deliveriesBase = '/api/v1/admin/email-deliveries';
const deadLettersBase = '/api/v1/admin/dead-letters';

export const emailHealthKeys = {
  all: ['admin', 'email-health'] as const,
  deliveries: () => [...emailHealthKeys.all, 'deliveries'] as const,
  deliveryList: (query: DeliveryQuery) => [...emailHealthKeys.deliveries(), query] as const,
  deadLetters: () => [...emailHealthKeys.all, 'dead-letters'] as const,
  deadLetterList: (query: DeadLetterQuery) => [...emailHealthKeys.deadLetters(), 'list', query] as const,
  deadLetterDetail: (module: string, id: string) => [...emailHealthKeys.deadLetters(), 'detail', module, id] as const,
};

/** `GET /api/v1/admin/email-deliveries`: one page, newest first (`FAILED` unless `status` says otherwise). */
export function useDeliveries(query: DeliveryQuery) {
  return useQuery({
    queryKey: emailHealthKeys.deliveryList(query),
    queryFn: async (): Promise<DeliveryPage> =>
      (await apiClient.get<DeliveryPage>(deliveriesBase, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET /api/v1/admin/dead-letters`: one page, newest first (`DEAD` unless `status` says otherwise). */
export function useDeadLetters(query: DeadLetterQuery) {
  return useQuery({
    queryKey: emailHealthKeys.deadLetterList(query),
    queryFn: async (): Promise<DeadLetterPage> =>
      (await apiClient.get<DeadLetterPage>(deadLettersBase, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET /api/v1/admin/dead-letters/{module}/{id}`: the full error and the envelope (null for a sensitive event). */
export function useDeadLetter(target: { module: string; id: string } | null) {
  return useQuery({
    queryKey: emailHealthKeys.deadLetterDetail(target?.module ?? '', target?.id ?? ''),
    queryFn: async (): Promise<DeadLetterDetail> =>
      (await apiClient.get<DeadLetterDetail>(`${deadLettersBase}/${target?.module}/${target?.id}`)).data,
    enabled: target !== null,
  });
}

/** `POST /{id}/retry` and `/{id}/discard`. Errors: `409 DELIVERY_STATE_INVALID`, `404`. */
export function useDeliveryAction(delivery: Delivery, action: 'retry' | 'discard') {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<void> => {
      await apiClient.post(`${deliveriesBase}/${delivery.id}/${action}`);
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: emailHealthKeys.deliveries() }),
  });
}

/**
 * `POST /{module}/{id}/redrive` (errors `409 DEAD_LETTER_STATE_INVALID`, `409 DEAD_LETTER_NOT_REDRIVABLE`, `404`) and
 * `DELETE /{module}/{id}` (errors `409 DEAD_LETTER_STATE_INVALID`, `404`).
 */
export function useDeadLetterAction(deadLetter: DeadLetter, action: 'redrive' | 'discard') {
  const queryClient = useQueryClient();
  const path = `${deadLettersBase}/${deadLetter.module}/${deadLetter.id}`;
  return useMutation({
    mutationFn: async (): Promise<void> => {
      if (action === 'redrive') {
        await apiClient.post(`${path}/redrive`);
      } else {
        await apiClient.delete(path);
      }
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: emailHealthKeys.deadLetters() }),
  });
}
