import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import { apiClient } from '../../../shared/api/client';
import { OAuthButtons } from './OAuthButtons';

function renderButtons() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <OAuthButtons />
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('OAuthButtons', () => {
  it('shows one link per configured provider when the server lists providers', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: [
        { id: 'google', name: 'Google' },
        { id: 'github', name: 'GitHub' },
      ],
    });

    renderButtons();

    const google = await screen.findByRole('link', { name: 'Continue with Google' });
    expect(google).toHaveAttribute('href', '/api/v1/auth/oauth/google/start');
    expect(screen.getByRole('link', { name: 'Continue with GitHub' })).toHaveAttribute(
      'href',
      '/api/v1/auth/oauth/github/start',
    );
    expect(get).toHaveBeenCalledWith('/api/v1/public/auth/providers');
  });

  it('shows nothing when no provider is configured', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });

    const { container } = renderButtons();

    await waitFor(() => expect(get).toHaveBeenCalled());
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
    expect(container).toBeEmptyDOMElement();
  });

  it('shows nothing when the providers cannot be loaded', async () => {
    const get = vi.spyOn(apiClient, 'get').mockRejectedValue(new Error('offline'));

    const { container } = renderButtons();

    await waitFor(() => expect(get).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });
});
