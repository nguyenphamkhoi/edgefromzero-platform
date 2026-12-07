import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { VerifyEmailPage } from './VerifyEmailPage';

function renderPage(entry: string) {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>
        <VerifyEmailPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('VerifyEmailPage', () => {
  it('posts the token of the fragment once and shows Email verified when the answer is 204', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 204 });
    renderPage('/verify-email#token=abc123');

    expect(await screen.findByRole('heading', { name: 'Email verified' })).toBeInTheDocument();
    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith('/api/v1/auth/verify-email', { token: 'abc123' });
    expect(screen.getByRole('link', { name: 'Go to log in' })).toHaveAttribute('href', '/login');
  });

  it('shows the invalid-link message and the resend form when the answer is TOKEN_INVALID', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(400, 'TOKEN_INVALID', 'x'));
    renderPage('/verify-email#token=used');

    expect(await screen.findByRole('heading', { name: 'This link is invalid or expired' })).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('This link is invalid or expired.');
    expect(screen.getByLabelText('Email')).toBeInTheDocument();
  });

  it('shows the invalid-link panel and posts nothing when the fragment has no token', () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/verify-email');

    expect(screen.getByRole('heading', { name: 'This link is invalid or expired' })).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('asks for a new link and shows the neutral answer when the resend form is sent', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 202 });
    renderPage('/verify-email');

    const user = userEvent.setup();
    await user.type(screen.getByLabelText('Email'), 'Bob@Example.com');
    await user.click(screen.getByRole('button', { name: 'Send a new link' }));

    expect(await screen.findByText(/we have sent a new link/)).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/auth/verify-email/resend', { email: 'bob@example.com' });
  });

  it('shows a field message and sends nothing when the resend email is invalid', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/verify-email');

    await userEvent.setup().click(screen.getByRole('button', { name: 'Send a new link' }));

    expect(await screen.findByText('Enter your email address.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });
});
