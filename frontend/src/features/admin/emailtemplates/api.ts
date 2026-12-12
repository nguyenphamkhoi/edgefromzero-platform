import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type {
  EmailTemplateListItem,
  EmailTemplatePreview,
  EmailTemplateView,
  PreviewEmailTemplateRequest,
  SaveEmailTemplateRequest,
} from './types';

export const emailTemplatesKeys = {
  all: ['admin', 'email-templates'] as const,
  list: () => [...emailTemplatesKeys.all, 'list'] as const,
  detail: (code: string) => [...emailTemplatesKeys.all, 'detail', code] as const,
};

const base = '/api/v1/admin/email-templates';

/** `GET /api/v1/admin/email-templates` (`listEmailTemplates`, `TEMPLATE_EDIT`): every template code. */
export function useEmailTemplates() {
  return useQuery({
    queryKey: emailTemplatesKeys.list(),
    queryFn: async (): Promise<EmailTemplateListItem[]> => (await apiClient.get<EmailTemplateListItem[]>(base)).data,
  });
}

/** `GET /api/v1/admin/email-templates/{code}` (`getEmailTemplate`): an unknown code is `404`. */
export function useEmailTemplate(code: string) {
  return useQuery({
    queryKey: emailTemplatesKeys.detail(code),
    queryFn: async (): Promise<EmailTemplateView> =>
      (await apiClient.get<EmailTemplateView>(`${base}/${encodeURIComponent(code)}`)).data,
  });
}

/**
 * `PUT /api/v1/admin/email-templates/{code}` (`updateEmailTemplate`) with the loaded `version`. Errors: `400
 * TEMPLATE_INVALID` (its `detail` names the construct), `400 VALIDATION_FAILED`, `409 TEMPLATE_VERSION_CONFLICT`.
 */
export function useSaveEmailTemplate(code: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: SaveEmailTemplateRequest): Promise<EmailTemplateView> =>
      (await apiClient.put<EmailTemplateView>(`${base}/${encodeURIComponent(code)}`, request)).data,
    onSuccess: (saved) => {
      queryClient.setQueryData(emailTemplatesKeys.detail(code), saved);
      return queryClient.invalidateQueries({ queryKey: emailTemplatesKeys.list() });
    },
  });
}

/** `POST /api/v1/admin/email-templates/{code}/preview` (`previewEmailTemplate`): the unsaved text with sample values. */
export function usePreviewEmailTemplate(code: string) {
  return useMutation({
    mutationFn: async (request: PreviewEmailTemplateRequest): Promise<EmailTemplatePreview> =>
      (await apiClient.post<EmailTemplatePreview>(`${base}/${encodeURIComponent(code)}/preview`, request)).data,
  });
}
