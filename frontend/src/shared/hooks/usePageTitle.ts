import { useEffect } from 'react';

export const TITLE_SUFFIX = ' · EdgeFromZero';

export function usePageTitle(title: string) {
  useEffect(() => {
    document.title = title + TITLE_SUFFIX;
  }, [title]);
}
