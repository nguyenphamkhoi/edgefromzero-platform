import { QueryClient } from '@tanstack/react-query';

/** The one query cache of the app; logout empties it so nothing of the member stays in memory. */
export const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } },
});
