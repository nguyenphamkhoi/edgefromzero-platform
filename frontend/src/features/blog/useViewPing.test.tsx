import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderHook, waitFor } from '@testing-library/react';
import { StrictMode, type ReactNode } from 'react';
import { ApiError } from '../../shared/api/ApiError';
import { apiClient } from '../../shared/api/client';
import { useViewPing } from './useViewPing';

function wrapper({ children }: { children: ReactNode }) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return (
    <StrictMode>
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    </StrictMode>
  );
}

afterEach(() => vi.restoreAllMocks());

describe('useViewPing', () => {
  it('posts one ping for the slug when the post has rendered, even after re-renders', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 204 });

    const { rerender } = renderHook(({ slug }: { slug: string | undefined }) => useViewPing(slug), {
      wrapper,
      initialProps: { slug: undefined as string | undefined },
    });
    expect(post).not.toHaveBeenCalled();

    rerender({ slug: 'ticks' });
    rerender({ slug: 'ticks' });

    await waitFor(() => expect(post).toHaveBeenCalledTimes(1));
    expect(post).toHaveBeenCalledWith('/api/v1/public/posts/ticks/views');
  });

  it('pings again when another post is shown', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 204 });

    const { rerender } = renderHook(({ slug }: { slug: string }) => useViewPing(slug), {
      wrapper,
      initialProps: { slug: 'ticks' },
    });
    rerender({ slug: 'bars' });

    await waitFor(() => expect(post).toHaveBeenCalledTimes(2));
    expect(post).toHaveBeenLastCalledWith('/api/v1/public/posts/bars/views');
  });

  it('ignores a failed ping without retrying when the server refuses it', async () => {
    const post = vi
      .spyOn(apiClient, 'post')
      .mockRejectedValue(new ApiError(429, 'RATE_LIMITED', 'Too many requests.', undefined, 5));

    const { result } = renderHook(() => useViewPing('ticks'), { wrapper });

    await waitFor(() => expect(post).toHaveBeenCalledTimes(1));
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(post).toHaveBeenCalledTimes(1);
    expect(result.current).toBeUndefined();
  });
});
