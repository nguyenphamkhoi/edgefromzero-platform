import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type {
  GotchaPage,
  PostDiscussion,
  PostSummaryPage,
  PublicPost,
  PublicSeries,
  PublicSitePage,
  ReadingProgressPage,
  SitePageSlug,
  TopicPostPage,
} from './types';

/**
 * The server lets a Site page and a public Post be cached for 60 s (`Cache-Control: public, max-age=60`); the client
 * keeps them as long.
 */
const PUBLIC_STALE_MS = 60_000;

export const blogKeys = {
  all: ['blog'] as const,
  sitePage: (slug: SitePageSlug) => [...blogKeys.all, 'site-page', slug] as const,
  posts: () => [...blogKeys.all, 'posts'] as const,
  postPage: (page: number, size: number) => [...blogKeys.posts(), 'page', page, size] as const,
  post: (slug: string) => [...blogKeys.posts(), 'post', slug] as const,
  discussion: (slug: string) => [...blogKeys.posts(), 'discussion', slug] as const,
  topicPosts: (slug: string, page: number, size: number) => [...blogKeys.posts(), 'topic', slug, page, size] as const,
  gotchas: (page: number, size: number) => [...blogKeys.posts(), 'gotchas', page, size] as const,
  series: (slug: string) => [...blogKeys.all, 'series', slug] as const,
  readingProgress: () => [...blogKeys.all, 'reading-progress'] as const,
  postProgress: (postId: string) => [...blogKeys.readingProgress(), 'post', postId] as const,
  seriesProgress: (slug: string) => [...blogKeys.readingProgress(), 'series', slug] as const,
};

/** `GET /api/v1/public/pages/{slug}` (`readSitePage`, CMS-18): public; any slug but the three is `404`. */
export function useSitePage(slug: SitePageSlug) {
  return useQuery({
    queryKey: blogKeys.sitePage(slug),
    queryFn: async (): Promise<PublicSitePage> =>
      (await apiClient.get<PublicSitePage>(`/api/v1/public/pages/${slug}`)).data,
    staleTime: PUBLIC_STALE_MS,
  });
}

/** `GET /api/v1/public/posts` (`listPublicPosts`, CMS-12): Published Posts, newest first; `page` from 0. */
export function usePublicPosts(page: number, size: number) {
  return useQuery({
    queryKey: blogKeys.postPage(page, size),
    queryFn: async (): Promise<PostSummaryPage> =>
      (await apiClient.get<PostSummaryPage>('/api/v1/public/posts', { params: { page, size } })).data,
    staleTime: PUBLIC_STALE_MS,
  });
}

/** `GET /api/v1/public/posts/{slug}` (`viewPublicPost`, CMS-12): `404` for an unknown or unpublished Slug. */
export function usePublicPost(slug: string) {
  return useQuery({
    queryKey: blogKeys.post(slug),
    queryFn: async (): Promise<PublicPost> =>
      (await apiClient.get<PublicPost>(`/api/v1/public/posts/${encodeURIComponent(slug)}`)).data,
    staleTime: PUBLIC_STALE_MS,
  });
}

/**
 * `GET /api/v1/public/posts/{slug}/discussion` (`viewPostDiscussion`, CMS-08): the Post's Discussion thread, `thread`
 * null until the forum created it; `404` for an unknown, unpublished or old Slug. No retry: the panel is optional.
 */
export function usePostDiscussion(slug: string) {
  return useQuery({
    queryKey: blogKeys.discussion(slug),
    queryFn: async (): Promise<PostDiscussion> =>
      (await apiClient.get<PostDiscussion>(`/api/v1/public/posts/${encodeURIComponent(slug)}/discussion`)).data,
    staleTime: PUBLIC_STALE_MS,
    retry: false,
  });
}

/**
 * `GET /api/v1/public/topics/{slug}/posts` (`listTopicPosts`, CMS-05): the Topic's Published Posts, newest first;
 * `404` for an unknown Topic or one with no Published Post.
 */
export function useTopicPosts(slug: string, page: number, size: number) {
  return useQuery({
    queryKey: blogKeys.topicPosts(slug, page, size),
    queryFn: async (): Promise<TopicPostPage> =>
      (
        await apiClient.get<TopicPostPage>(`/api/v1/public/topics/${encodeURIComponent(slug)}/posts`, {
          params: { page, size },
        })
      ).data,
    staleTime: PUBLIC_STALE_MS,
  });
}

/** `GET /api/v1/public/gotchas` (`listGotchas`, CMS-05): Published Gotchas, newest first; `page` from 0. */
export function useGotchas(page: number, size: number) {
  return useQuery({
    queryKey: blogKeys.gotchas(page, size),
    queryFn: async (): Promise<GotchaPage> =>
      (await apiClient.get<GotchaPage>('/api/v1/public/gotchas', { params: { page, size } })).data,
    staleTime: PUBLIC_STALE_MS,
  });
}

/** `GET /api/v1/public/series/{slug}` (`viewPublicSeries`, CMS-04): `404` for an unknown Slug. */
export function usePublicSeries(slug: string) {
  return useQuery({
    queryKey: blogKeys.series(slug),
    queryFn: async (): Promise<PublicSeries> =>
      (await apiClient.get<PublicSeries>(`/api/v1/public/series/${encodeURIComponent(slug)}`)).data,
    staleTime: PUBLIC_STALE_MS,
  });
}

/**
 * `POST /api/v1/public/posts/{slug}/views` (`recordPostView`, CMS-13): `204` for every Published Post, counted or not.
 * No retry: a lost ping is a lost view, never a second request.
 */
export function useRecordPostView() {
  return useMutation({
    mutationFn: async (slug: string): Promise<void> => {
      await apiClient.post(`/api/v1/public/posts/${encodeURIComponent(slug)}/views`);
    },
    retry: false,
  });
}

/**
 * `GET /api/v1/me/reading-progress?postId=` (`listMyReadingProgress`, CMS-14): whether the signed-in Member has read
 * this Post. Only for a signed-in Member (`enabled`); guests never ask.
 */
export function usePostReadingProgress(postId: string, enabled: boolean) {
  return useQuery({
    queryKey: blogKeys.postProgress(postId),
    queryFn: async (): Promise<ReadingProgressPage> =>
      (await apiClient.get<ReadingProgressPage>('/api/v1/me/reading-progress', { params: { postId, size: 1 } })).data,
    enabled,
  });
}

/**
 * `GET /api/v1/me/reading-progress?seriesSlug=` (`listMyReadingProgress`, CMS-14): the Lessons of the Series the
 * signed-in Member has read, newest first (at most 100; `total` counts them all). One call serves every slot of the
 * Series page; guests never ask.
 */
export function useSeriesReadingProgress(seriesSlug: string, enabled: boolean) {
  return useQuery({
    queryKey: blogKeys.seriesProgress(seriesSlug),
    queryFn: async (): Promise<ReadingProgressPage> =>
      (
        await apiClient.get<ReadingProgressPage>('/api/v1/me/reading-progress', {
          params: { seriesSlug, size: 100 },
        })
      ).data,
    enabled,
  });
}

/**
 * `PUT` (`markPostRead`) or `DELETE` (`markPostUnread`) `/api/v1/me/reading-progress/{postId}` (CMS-14): both `204`
 * and idempotent. Every Reading progress key (the Post's and the Series pages') is invalidated afterwards.
 */
export function useSetPostRead() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ postId, read }: { postId: string; read: boolean }): Promise<void> => {
      const path = `/api/v1/me/reading-progress/${encodeURIComponent(postId)}`;
      if (read) await apiClient.put(path);
      else await apiClient.delete(path);
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: blogKeys.readingProgress() }),
  });
}
