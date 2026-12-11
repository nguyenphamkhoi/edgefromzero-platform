import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { SubscribeConfirmPage } from './SubscribeConfirmPage';

function Address() {
  const { pathname, hash } = useLocation();
  return <div data-testid="address">{pathname + hash}</div>;
}

function renderPage(entry: string) {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>
        <Routes>
          <Route
            path="/subscribe/confirm"
            element={
              <>
                <SubscribeConfirmPage />
                <Address />
              </>
            }
          />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('SubscribeConfirmPage', () => {
  it('posts the token once, removes it from the address and shows success when the token is valid', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { status: 'CONFIRMED' } });
    renderPage('/subscribe/confirm#token=abc_123-x');

    expect(await screen.findByRole('heading', { name: 'You are subscribed' })).toBeInTheDocument();
    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith('/api/v1/public/newsletter/confirmation', { token: 'abc_123-x' });
    expect(screen.getByTestId('address')).toHaveTextContent(/^\/subscribe\/confirm$/);
    expect(document.title).toContain('Confirm your subscription');
  });

  it('shows "This link has expired" with a link back to the form when the token is invalid', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(400, 'NEWSLETTER_TOKEN_INVALID', 'x'));
    renderPage('/subscribe/confirm#token=used');

    expect(await screen.findByRole('heading', { name: 'This link has expired' })).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('This link has expired or was already used.');
    expect(screen.getByRole('link', { name: 'Subscribe again' })).toHaveAttribute('href', '/subscribe/');
  });

  it('posts nothing and shows the expired page when the link has no token', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/subscribe/confirm');

    expect(await screen.findByRole('heading', { name: 'This link has expired' })).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });
});
