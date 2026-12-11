import { useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { blogKeys } from './api';
import type { PublicPost } from './types';

/**
 * CMS-06: an old Slug answers `301` to the new one and the browser follows it, so the Post arrives with a `slug` that
 * differs from the route's. The page then replaces the browser address with the Post's own (query and hash kept) and
 * seeds the new address's query, so it loads no second time.
 */
export function useCanonicalSlug(routeSlug: string, post: PublicPost | undefined): void {
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();
  const slug = post?.slug;

  useEffect(() => {
    if (!post || !slug || slug === routeSlug) return;
    queryClient.setQueryData(blogKeys.post(slug), post);
    void navigate(`/posts/${slug}/${location.search}${location.hash}`, { replace: true });
  }, [post, slug, routeSlug, location.search, location.hash, navigate, queryClient]);
}
