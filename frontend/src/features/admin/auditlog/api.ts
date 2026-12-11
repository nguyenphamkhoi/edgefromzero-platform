import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { AuditLogPage, AuditLogQuery } from './types';

export const auditLogKeys = {
  all: ['admin', 'audit-log'] as const,
  list: (query: AuditLogQuery) => [...auditLogKeys.all, 'list', query] as const,
};

/** `GET /api/v1/admin/audit-log`: one page of the audit log, newest first. */
export function useAuditLog(query: AuditLogQuery) {
  return useQuery({
    queryKey: auditLogKeys.list(query),
    queryFn: async (): Promise<AuditLogPage> => {
      const response = await apiClient.get<AuditLogPage>('/api/v1/admin/audit-log', { params: query });
      return response.data;
    },
    placeholderData: keepPreviousData,
  });
}
