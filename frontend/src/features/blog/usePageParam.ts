import { useSearchParams } from 'react-router-dom';

/**
 * The page of a public list from the address (`?page=2` from the second page on, CMS-12): `page` counts from 1 and
 * `show` moves to another page and back to the top.
 */
export function usePageParam(): { page: number; show: (next: number) => void } {
  const [params, setParams] = useSearchParams();
  const page = Math.max(1, Number.parseInt(params.get('page') ?? '1', 10) || 1);

  function show(next: number) {
    setParams(next === 1 ? {} : { page: String(next) });
    window.scrollTo?.(0, 0);
  }

  return { page, show };
}
