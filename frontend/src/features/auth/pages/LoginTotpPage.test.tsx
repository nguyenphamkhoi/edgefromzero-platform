import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAuthStore } from '../../../shared/auth/authStore';
import { fakeToken } from '../../../test/fakeToken';
import { useMfaTicketStore } from '../mfaTicketStore';
import { LoginTotpPage } from './LoginTotpPage';

function renderPage(url = '/login/totp') {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[url]}>
        <Routes>
          <Route path="/login/totp" element={<LoginTotpPage />} />
          <Route path="/login" element={<p>Login page</p>} />
          <Route path="/" element={<p>Home</p>} />
          <Route path="/journal" element={<p>Journal</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

async function enter(label: string, value: string, button = 'Verify') {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText(label), value);
  await user.click(screen.getByRole('button', { name: button }));
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.getState().clear();
  useMfaTicketStore.getState().clear();
});

describe('LoginTotpPage', () => {
  it('goes back to the login page when there is no ticket', () => {
    renderPage();

    expect(screen.getByText('Login page')).toBeInTheDocument();
  });

  it('goes on to next when there is no ticket but the member is signed in', () => {
    useAuthStore.getState().setSession(fakeToken({ sub: 'u1', mfa: true }));

    renderPage('/login/totp?next=%2Fjournal');

    expect(screen.getByText('Journal')).toBeInTheDocument();
  });

  it('sends the ticket and the code and goes to next when the code is right', async () => {
    useMfaTicketStore.getState().set('ticket-1');
    const accessToken = fakeToken({ sub: 'u1', mfa: true });
    const post = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValue({ data: { accessToken, expiresIn: 900, mfaRequired: false } });
    renderPage('/login/totp?next=%2Fjournal');

    await enter('Code', '123456');

    expect(await screen.findByText('Journal')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith(
      '/api/v1/auth/login/totp',
      { mfaTicket: 'ticket-1', code: '123456' },
      { withCredentials: true },
    );
    expect(useAuthStore.getState().user?.mfa).toBe(true);
    expect(useMfaTicketStore.getState().ticket).toBeNull();
  });

  it('shows a field message and sends nothing when the code is not 6 digits', async () => {
    useMfaTicketStore.getState().set('ticket-1');
    const post = vi.spyOn(apiClient, 'post');
    renderPage();

    await enter('Code', '12');

    expect(await screen.findByText('Enter the 6-digit code from your authenticator app.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('sends a recovery code in upper case when the member switches to recovery codes', async () => {
    useMfaTicketStore.getState().set('ticket-1');
    const post = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValue({ data: { accessToken: fakeToken({ sub: 'u1' }), expiresIn: 900, mfaRequired: false } });
    renderPage();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Use a recovery code' }));
    await enter('Recovery code', 'abcde-fg234');

    expect(await screen.findByText('Home')).toBeInTheDocument();
    expect(post.mock.calls[0]?.[1]).toEqual({ mfaTicket: 'ticket-1', code: 'ABCDE-FG234' });
  });

  it('shows the invalid-code message in a focused alert when the answer is 401', async () => {
    useMfaTicketStore.getState().set('ticket-1');
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(401, 'MFA_CODE_INVALID', errorMessage('MFA_CODE_INVALID')),
    );
    renderPage();

    await enter('Code', '123456');

    expect(await screen.findByRole('alert')).toHaveTextContent('That code is not valid.');
    expect(screen.getByRole('alert').parentElement).toHaveFocus();
    expect(useAuthStore.getState().accessToken).toBeNull();
  });

  it('shows the wait from Retry-After and keeps the ticket when the answer is 429', async () => {
    useMfaTicketStore.getState().set('ticket-1');
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(429, 'RATE_LIMITED', errorMessage('RATE_LIMITED', 600), [], 600),
    );
    renderPage();

    await enter('Code', '123456');

    expect(await screen.findByRole('alert')).toHaveTextContent('Please wait 10 minutes');
    expect(useMfaTicketStore.getState().ticket).toBe('ticket-1');
  });

  it('disables the button and offers the login page when the ticket expired', async () => {
    useMfaTicketStore.getState().set('ticket-1');
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(401, 'MFA_TICKET_INVALID', errorMessage('MFA_TICKET_INVALID')),
    );
    renderPage();

    await enter('Code', '123456');

    expect(await screen.findByRole('alert')).toHaveTextContent('Please log in again.');
    expect(screen.getByRole('button', { name: /Verify/ })).toBeDisabled();
    expect(screen.getByRole('link', { name: 'Back to log in' })).toHaveAttribute('href', '/login');
  });
});
