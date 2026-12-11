import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { ForgotPasswordPage } from './ForgotPasswordPage';
import { AcceptInvitationPage, ResetPasswordPage } from './SetPasswordPage';

function renderPage(entry: string, page: React.ReactNode) {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>{page}</MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('ForgotPasswordPage', () => {
  it('posts the normalised email and shows the neutral answer when the form is sent', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 202 });
    renderPage('/forgot-password', <ForgotPasswordPage />);

    const user = userEvent.setup();
    await user.type(screen.getByLabelText('Email'), 'Bob@Example.com');
    await user.click(screen.getByRole('button', { name: 'Send the link' }));

    expect(await screen.findByText(/If an account exists, we sent a link/)).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/auth/password/forgot', { email: 'bob@example.com' });
  });

  it('shows a field message and sends nothing when the email is empty', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/forgot-password', <ForgotPasswordPage />);

    await userEvent.setup().click(screen.getByRole('button', { name: 'Send the link' }));

    expect(await screen.findByText('Enter your email address.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });
});

describe('ResetPasswordPage', () => {
  async function fill(password: string, confirm: string) {
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('New password'), password);
    await user.type(screen.getByLabelText('Type it again'), confirm);
    await user.click(screen.getByRole('button', { name: 'Change password' }));
  }

  it('posts the token of the fragment with the new password and shows the success panel', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 204 });
    renderPage('/reset-password#token=abc123', <ResetPasswordPage />);

    await fill('a-long-new-passphrase', 'a-long-new-passphrase');

    expect(await screen.findByRole('heading', { name: 'Password saved' })).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/auth/password/reset', {
      token: 'abc123',
      newPassword: 'a-long-new-passphrase',
    });
    expect(screen.getByRole('link', { name: 'Go to log in' })).toHaveAttribute('href', '/login');
  });

  it('shows a mismatch message and sends nothing when the two passwords differ', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/reset-password#token=abc123', <ResetPasswordPage />);

    await fill('a-long-new-passphrase', 'another-passphrase');

    expect(await screen.findByText('The two passwords do not match.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('shows the weak-password message on the field when the answer is PASSWORD_TOO_WEAK', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(400, 'PASSWORD_TOO_WEAK', 'x'));
    renderPage('/reset-password#token=abc123', <ResetPasswordPage />);

    await fill('password1234', 'password1234');

    expect(await screen.findByText(/too common or too weak/)).toBeInTheDocument();
    expect(screen.getByLabelText('New password')).toBeInTheDocument();
  });

  it('offers a new link when the answer is TOKEN_INVALID', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(400, 'TOKEN_INVALID', 'x'));
    renderPage('/reset-password#token=used', <ResetPasswordPage />);

    await fill('a-long-new-passphrase', 'a-long-new-passphrase');

    expect(await screen.findByRole('heading', { name: 'This link is invalid or expired' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Send me a new link' })).toHaveAttribute('href', '/forgot-password');
  });

  it('shows the invalid-link panel and posts nothing when the fragment has no token', () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/reset-password', <ResetPasswordPage />);

    expect(screen.getByRole('heading', { name: 'This link is invalid or expired' })).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });
});

describe('AcceptInvitationPage', () => {
  it('posts the token with the password to the invitation endpoint and shows the success panel', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 204 });
    renderPage('/accept-invitation#token=inv1', <AcceptInvitationPage />);

    const user = userEvent.setup();
    await user.type(screen.getByLabelText('New password'), 'a-long-new-passphrase');
    await user.type(screen.getByLabelText('Type it again'), 'a-long-new-passphrase');
    await user.click(screen.getByRole('button', { name: 'Set password' }));

    expect(await screen.findByRole('heading', { name: 'Password saved' })).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/auth/invitation/accept', {
      token: 'inv1',
      password: 'a-long-new-passphrase',
    });
  });
});
