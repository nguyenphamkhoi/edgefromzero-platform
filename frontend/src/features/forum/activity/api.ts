import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { ActivityKind, ActivityPage, MemberForumSummary } from './types';
import { ACTIVITY_PAGE_SIZE } from './types';

export const memberActivityKeys = {
  all: ['forum', 'member-activity'] as const,
  summary: (handle: string) => [...memberActivityKeys.all, handle, 'summary'] as const,
  list: (handle: string, kind: ActivityKind, page: number) =>
    [...memberActivityKeys.all, handle, 'list', kind, page] as const,
};

function membersPath(handle: string): string {
  return `/api/v1/public/forum/members/${encodeURIComponent(handle)}`;
}

/** `GET /api/v1/public/forum/members/{handle}/summary` (FRM-13): the counts of a member's visible forum posts. */
export function useMemberForumSummary(handle: string) {
  return useQuery({
    queryKey: memberActivityKeys.summary(handle),
    queryFn: async (): Promise<MemberForumSummary> =>
      (await apiClient.get<MemberForumSummary>(`${membersPath(handle)}/summary`)).data,
    enabled: handle !== '',
  });
}

/**
 * `GET /api/v1/public/forum/members/{handle}/activity?kind=&page=&size=` (FRM-13): one page of a list, `page` from 0.
 * Errors: `400 VALIDATION_FAILED`, `404 NOT_FOUND`.
 */
export function useMemberForumActivity(handle: string, kind: ActivityKind, page: number) {
  return useQuery({
    queryKey: memberActivityKeys.list(handle, kind, page),
    queryFn: async (): Promise<ActivityPage> =>
      (
        await apiClient.get<ActivityPage>(`${membersPath(handle)}/activity`, {
          params: { kind, page, size: ACTIVITY_PAGE_SIZE },
        })
      ).data,
    enabled: handle !== '',
  });
}
