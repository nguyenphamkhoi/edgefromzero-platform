import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { ConfirmEmailChangePage } from './ConfirmEmailChangePage';

function renderPage(entry: string) {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>
        <ConfirmEmailChangePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('ConfirmEmailChangePage', () => {
  it('posts the token of the fragment once and shows Email changed when the answer is 204', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 204 });
    renderPage('/confirm-email-change#token=abc123');

    expect(await screen.findByRole('heading', { name: 'Email changed' })).toBeInTheDocument();
    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith('/api/v1/auth/email-change/confirm', { token: 'abc123' });
  });

  it('shows the invalid-link message when the answer is TOKEN_INVALID', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(400, 'TOKEN_INVALID', 'x'));
    renderPage('/confirm-email-change#token=used');

    expect(await screen.findByRole('heading', { name: 'This link is invalid or expired' })).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('This link is invalid or expired.');
  });

  it('says the address is in use when the answer is EMAIL_TAKEN', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(409, 'EMAIL_TAKEN', 'x'));
    renderPage('/confirm-email-change#token=late');

    expect(await screen.findByRole('heading', { name: 'This address cannot be used' })).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('That email address is already in use.');
  });

  it('shows the invalid-link panel and posts nothing when the fragment has no token', () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/confirm-email-change');

    expect(screen.getByRole('heading', { name: 'This link is invalid or expired' })).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });
});
