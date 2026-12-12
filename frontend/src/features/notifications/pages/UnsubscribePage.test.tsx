import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { UnsubscribePage } from './UnsubscribePage';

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
            path="/unsubscribe"
            element={
              <>
                <UnsubscribePage />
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

describe('UnsubscribePage', () => {
  it('removes the token from the address and posts nothing until the button is pressed when the link is opened', () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/unsubscribe#token=abc_123-x');

    expect(screen.getByTestId('address')).toHaveTextContent(/^\/unsubscribe$/);
    expect(screen.getByRole('button', { name: 'Unsubscribe from these emails' })).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('posts the token once and shows the same answer for every token when the button is pressed', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 200, data: {} });
    renderPage('/unsubscribe#token=abc_123-x');

    fireEvent.click(screen.getByRole('button', { name: 'Unsubscribe from these emails' }));

    expect(await screen.findByRole('heading', { name: 'Unsubscribed' })).toBeInTheDocument();
    expect(screen.getByText('If the link was valid, these emails are now off.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'notification preferences' })).toHaveAttribute(
      'href',
      '/account/preferences',
    );
    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith('/api/v1/public/unsubscribe/abc_123-x');
  });

  it('shows the error message and keeps the button when the request fails', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(429, 'RATE_LIMITED', 'x'));
    renderPage('/unsubscribe#token=abc');

    fireEvent.click(screen.getByRole('button', { name: 'Unsubscribe from these emails' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Too many requests.');
    expect(screen.getByRole('button', { name: 'Unsubscribe from these emails' })).toBeInTheDocument();
  });

  it('shows the incomplete-link text and no button when the fragment has no token', () => {
    renderPage('/unsubscribe');

    expect(screen.getByText(/This link is incomplete/)).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });
});
