import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';
import { apiClient } from '../../shared/api/client';
import type { AvatarResponse, MemberSuggestion, ProfileView, PublicProfile, UpdateProfileRequest } from './types';

export const profileKeys = {
  all: ['profile'] as const,
  me: () => [...profileKeys.all, 'me'] as const,
  member: (handle: string) => [...profileKeys.all, 'member', handle] as const,
  suggestions: (prefix: string) => [...profileKeys.all, 'suggestions', prefix] as const,
};

/**
 * FRM-05: `GET /api/v1/public/members?prefix=` for the editor's `@` list; answers a function the editor calls with the
 * typed prefix (2–20 characters), each prefix cached for a minute.
 */
export function useMemberSuggestions() {
  const queryClient = useQueryClient();
  return useCallback(
    (prefix: string): Promise<MemberSuggestion[]> => {
      const lower = prefix.toLowerCase();
      return queryClient.fetchQuery({
        queryKey: profileKeys.suggestions(lower),
        queryFn: async () =>
          (await apiClient.get<MemberSuggestion[]>('/api/v1/public/members', { params: { prefix: lower } })).data,
        staleTime: 60_000,
      });
    },
    [queryClient],
  );
}

/** `GET /api/v1/me`: the signed-in member's own profile. */
export function useMyProfile() {
  return useQuery({
    queryKey: profileKeys.me(),
    queryFn: async (): Promise<ProfileView> => (await apiClient.get<ProfileView>('/api/v1/me')).data,
  });
}

/** `PATCH /api/v1/me`: only the sent fields change; the answer is the whole profile. */
export function useUpdateProfile() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: UpdateProfileRequest): Promise<ProfileView> =>
      (await apiClient.patch<ProfileView>('/api/v1/me', request)).data,
    onSuccess: (profile) => {
      queryClient.setQueryData(profileKeys.me(), profile);
      void queryClient.invalidateQueries({ queryKey: [...profileKeys.all, 'member'] });
    },
  });
}

/** `PUT /api/v1/me/avatar`: multipart `file`; the server crops it to 256x256 and re-encodes it. */
export function useUploadAvatar() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (file: File): Promise<AvatarResponse> => {
      const body = new FormData();
      body.append('file', file);
      return (await apiClient.put<AvatarResponse>('/api/v1/me/avatar', body)).data;
    },
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: profileKeys.all }),
  });
}

/** `DELETE /api/v1/me/avatar` answers 204. */
export function useRemoveAvatar() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<void> => {
      await apiClient.delete('/api/v1/me/avatar');
    },
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: profileKeys.all }),
  });
}

/** `GET /api/v1/public/members/{handle}`: public fields only; an unknown or deleted member is `404`. */
export function usePublicMember(handle: string) {
  return useQuery({
    queryKey: profileKeys.member(handle),
    queryFn: async (): Promise<PublicProfile> =>
      (await apiClient.get<PublicProfile>(`/api/v1/public/members/${encodeURIComponent(handle)}`)).data,
    retry: false,
  });
}
