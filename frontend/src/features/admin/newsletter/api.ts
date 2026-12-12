import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import {
  PROGRESS_POLL_MS,
  type CreateNewsletterIssueRequest,
  type KitImportResult,
  type NewsletterIssuePage,
  type NewsletterIssuePreview,
  type NewsletterIssueQuery,
  type NewsletterIssueView,
  type UpdateNewsletterIssueRequest,
} from './types';

export const newsletterKeys = {
  all: ['admin', 'newsletter-issues'] as const,
  lists: () => [...newsletterKeys.all, 'list'] as const,
  list: (query: NewsletterIssueQuery) => [...newsletterKeys.lists(), query] as const,
  detail: (id: string) => [...newsletterKeys.all, 'detail', id] as const,
  preview: (id: string) => [...newsletterKeys.all, 'preview', id] as const,
};

const base = '/api/v1/admin/newsletter/issues';

/** `GET /api/v1/admin/newsletter/issues` (`listNewsletterIssues`, `NEWSLETTER_SEND`): one page, newest first. */
export function useNewsletterIssues(query: NewsletterIssueQuery) {
  return useQuery({
    queryKey: newsletterKeys.list(query),
    queryFn: async (): Promise<NewsletterIssuePage> =>
      (await apiClient.get<NewsletterIssuePage>(base, { params: query })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET /api/v1/admin/newsletter/issues/{id}` (`getNewsletterIssue`): read again every 5 s while it is `SENDING`. */
export function useNewsletterIssue(id: string) {
  return useQuery({
    queryKey: newsletterKeys.detail(id),
    queryFn: async (): Promise<NewsletterIssueView> => (await apiClient.get<NewsletterIssueView>(`${base}/${id}`)).data,
    refetchInterval: (query) => (query.state.data?.status === 'SENDING' ? PROGRESS_POLL_MS : false),
  });
}

/** `GET /api/v1/admin/newsletter/issues/{id}/preview` (`previewNewsletterIssue`): the saved issue as a Subscriber gets it. */
export function useNewsletterIssuePreview(id: string) {
  return useQuery({
    queryKey: newsletterKeys.preview(id),
    queryFn: async (): Promise<NewsletterIssuePreview> =>
      (await apiClient.get<NewsletterIssuePreview>(`${base}/${id}/preview`)).data,
  });
}

function useSaved() {
  const queryClient = useQueryClient();
  return (saved: NewsletterIssueView) => {
    queryClient.setQueryData(newsletterKeys.detail(saved.id), saved);
    return Promise.all([
      queryClient.invalidateQueries({ queryKey: newsletterKeys.lists() }),
      queryClient.invalidateQueries({ queryKey: newsletterKeys.preview(saved.id) }),
    ]);
  };
}

/** `POST /api/v1/admin/newsletter/issues` (`createNewsletterIssue`): a new `DRAFT`. Errors: `400 VALIDATION_FAILED`. */
export function useCreateNewsletterIssue() {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (request: CreateNewsletterIssueRequest): Promise<NewsletterIssueView> =>
      (await apiClient.post<NewsletterIssueView>(base, request)).data,
    onSuccess: saved,
  });
}

/**
 * `POST /api/v1/admin/newsletter/issues/from-post/{postId}` (`createNewsletterIssueFromPost`): a `DRAFT` with the post's
 * title, excerpt and link. Errors: `404 NOT_FOUND`, `409 POST_NOT_PUBLISHED`.
 */
export function useCreateNewsletterIssueFromPost() {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (postId: string): Promise<NewsletterIssueView> =>
      (await apiClient.post<NewsletterIssueView>(`${base}/from-post/${postId}`)).data,
    onSuccess: saved,
  });
}

/**
 * `PUT /api/v1/admin/newsletter/issues/{id}` (`updateNewsletterIssue`) with the loaded `version`. Errors: `400`,
 * `409 ISSUE_NOT_EDITABLE`, `409 CONFLICT` (someone saved it in the meantime).
 */
export function useUpdateNewsletterIssue(id: string) {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (request: UpdateNewsletterIssueRequest): Promise<NewsletterIssueView> =>
      (await apiClient.put<NewsletterIssueView>(`${base}/${id}`, request)).data,
    onSuccess: saved,
  });
}

/**
 * `POST /api/v1/admin/newsletter/issues/{id}/test` (`sendNewsletterTest`): one email to the caller's own address.
 * Errors: `409 EMAIL_NOT_AVAILABLE`, `429 RATE_LIMITED`.
 */
export function useSendNewsletterTest(id: string) {
  return useMutation({
    mutationFn: async (): Promise<void> => {
      await apiClient.post(`${base}/${id}/test`);
    },
  });
}

/**
 * `POST /api/v1/admin/newsletter/issues/{id}/send` (`startNewsletterSend`): `DRAFT` to `SENDING` for every confirmed
 * subscriber. Errors: `409 ISSUE_NOT_SENDABLE`, `409 ISSUE_SEND_IN_PROGRESS`, `409 NO_RECIPIENTS`.
 */
export function useStartNewsletterSend(id: string) {
  const saved = useSaved();
  return useMutation({
    mutationFn: async (): Promise<NewsletterIssueView> =>
      (await apiClient.post<NewsletterIssueView>(`${base}/${id}/send`)).data,
    onSuccess: saved,
  });
}

/** What the Kit import endpoint takes: the export, whether to store, and whether to read every row as confirmed. */
export interface KitImportRequest {
  file: File;
  dryRun: boolean;
  assumeConfirmed: boolean;
}

/**
 * `POST /api/v1/admin/newsletter/subscribers/import` (`importKitSubscribers`, `NEWSLETTER_SEND`): multipart `file`;
 * `dryRun=true` counts and stores nothing, `dryRun=false` imports in one transaction. No email is sent. Errors:
 * `400 VALIDATION_FAILED`, `NEWSLETTER_IMPORT_INVALID` (detail names the problem), `NEWSLETTER_IMPORT_TOO_LARGE`,
 * `413` (more than 10 MB).
 */
export function useImportKitSubscribers() {
  return useMutation({
    mutationFn: async ({ file, dryRun, assumeConfirmed }: KitImportRequest): Promise<KitImportResult> => {
      const body = new FormData();
      body.append('file', file);
      return (
        await apiClient.post<KitImportResult>('/api/v1/admin/newsletter/subscribers/import', body, {
          params: { dryRun, assumeConfirmed },
        })
      ).data;
    },
  });
}
