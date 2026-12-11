import { useMutation } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { FiledReport, ReportContentRequest } from './types';

/**
 * `POST /api/v1/forum/reports` (`reportContent`, FRM-12). Errors: `400 VALIDATION_FAILED`, `404 NOT_FOUND`,
 * `409 REPORT_ALREADY_OPEN`, `409 REPORT_OWN_TARGET`, `429 RATE_LIMITED`. Nothing the reporter sees changes, so no
 * query is invalidated.
 */
export function useReportContent() {
  return useMutation({
    mutationFn: async (request: ReportContentRequest): Promise<FiledReport> =>
      (await apiClient.post<FiledReport>('/api/v1/forum/reports', request)).data,
  });
}
