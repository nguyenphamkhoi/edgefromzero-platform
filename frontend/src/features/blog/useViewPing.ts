import { useEffect, useRef } from 'react';
import { useRecordPostView } from './api';

/**
 * The view ping of the Post page (CMS-13): one `POST` once the Post has rendered (`slug` is set only then), once per
 * page load and Slug, React's development double effects included. Errors are ignored and never retried; the page shows
 * no count.
 */
export function useViewPing(slug: string | undefined): void {
  const { mutate } = useRecordPostView();
  const pinged = useRef<string | null>(null);
  useEffect(() => {
    if (!slug || pinged.current === slug) return;
    pinged.current = slug;
    mutate(slug);
  }, [slug, mutate]);
}
