import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { Dashboard } from './types';

export const dashboardKeys = {
  all: ['admin', 'dashboard'] as const,
};

/** `GET /api/v1/admin/dashboard` (`readDashboard`, `DASHBOARD_VIEW`): refetched on window focus and every 60 s. */
export function useDashboard() {
  return useQuery({
    queryKey: dashboardKeys.all,
    queryFn: async (): Promise<Dashboard> => (await apiClient.get<Dashboard>('/api/v1/admin/dashboard')).data,
    refetchOnWindowFocus: true,
    refetchInterval: 60_000,
  });
}
