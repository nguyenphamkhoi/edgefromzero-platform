import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAuthStore } from '../../../shared/auth/authStore';
import { useMfaTicketStore } from '../mfaTicketStore';
import { safeNext } from '../safeNext';
import { LoginPage } from './LoginPage';

function Step2() {
  const { search } = useLocation();
  return (
    <>
      <p>At the second step</p>
      <p>{decodeURIComponent(search)}</p>
    </>
  );
}

function renderPage(url: string | { pathname: string; state: unknown } = '/login') {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[url]}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/login/totp" element={<Step2 />} />
          <Route path="/" element={<p>Home</p>} />
          <Route path="/journal" element={<p>Journal</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function token(claims: Record<string, unknown>) {
  return `h.${btoa(JSON.stringify(claims))}.s`;
}

async function fillAndSubmit() {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('Email'), 'bob@example.com');
  await user.type(screen.getByLabelText('Password'), 'a-long-password');
  await user.click(screen.getByRole('button', { name: 'Log in' }));
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.getState().clear();
  useAuthStore.setState({ sessionEnded: false });
  useMfaTicketStore.getState().clear();
});

describe('LoginPage', () => {
  it('shows the deletion notice with the due date when the member comes from the deletion request', () => {
    renderPage({ pathname: '/login', state: { deletionDueAt: '2026-12-17T10:00:00Z' } });

    expect(screen.getByRole('status')).toHaveTextContent(
      /Your account will be deleted on 17 December 2026.*Log in before then to cancel\./,
    );
  });

  it('shows no deletion notice for a missing or invalid date', () => {
    renderPage({ pathname: '/login', state: { deletionDueAt: 'not a date' } });

    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it('sets the page title when it renders', () => {
    renderPage();

    expect(document.title).toBe('Log in · EdgeFromZero');
  });

  it('shows field messages and sends nothing when the form is empty', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Log in' }));

    expect(await screen.findByText('Enter your email address.')).toBeInTheDocument();
    expect(screen.getByText('Enter your password.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('keeps the token in memory and goes to next when the login succeeds', async () => {
    const accessToken = token({ sub: 'u1', handle: 'bob_1', perms: [] });
    vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { accessToken, expiresIn: 900, mfaRequired: false } });
    renderPage('/login?next=%2Fjournal');

    await fillAndSubmit();

    expect(await screen.findByText('Journal')).toBeInTheDocument();
    expect(useAuthStore.getState().accessToken).toBe(accessToken);
    expect(useAuthStore.getState().user?.handle).toBe('bob_1');
  });

  it('goes to the home page when there is no next', async () => {
    vi.spyOn(apiClient, 'post').mockResolvedValue({
      data: { accessToken: token({ sub: 'u1' }), expiresIn: 900, mfaRequired: false },
    });
    renderPage();

    await fillAndSubmit();

    expect(await screen.findByText('Home')).toBeInTheDocument();
  });

  it('shows the invalid-credentials message in a focused alert when the answer is 401', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(401, 'INVALID_CREDENTIALS', errorMessage('INVALID_CREDENTIALS')),
    );
    renderPage();

    await fillAndSubmit();

    expect(await screen.findByRole('alert')).toHaveTextContent('The email or password is not correct.');
    expect(screen.getByRole('alert').parentElement).toHaveFocus();
    expect(useAuthStore.getState().accessToken).toBeNull();
  });

  it('tells the member the session ended when the server closed it after a token reuse', () => {
    useAuthStore.getState().endSession();

    renderPage();

    expect(screen.getByRole('alert')).toHaveTextContent('Your session ended; log in again.');
  });

  it('shows the wait from Retry-After when the answer is 429', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(429, 'RATE_LIMITED', errorMessage('RATE_LIMITED', 600), [], 600),
    );
    renderPage();

    await fillAndSubmit();

    expect(await screen.findByRole('alert')).toHaveTextContent('Please wait 10 minutes');
  });

  it('keeps the ticket in memory and goes to the second step when the account has two-factor authentication', async () => {
    vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { mfaRequired: true, mfaTicket: 'ticket-1' } });
    renderPage('/login?next=%2Fjournal');

    await fillAndSubmit();

    expect(await screen.findByText('At the second step')).toBeInTheDocument();
    expect(screen.getByText('?next=/journal')).toBeInTheDocument();
    expect(useMfaTicketStore.getState().ticket).toBe('ticket-1');
    expect(useAuthStore.getState().accessToken).toBeNull();
  });

  it('links to register and to resend verification when it renders', () => {
    renderPage();

    expect(screen.getByRole('link', { name: 'Register' })).toHaveAttribute('href', '/register');
    expect(screen.getByRole('link', { name: 'Send a new verification link' })).toHaveAttribute(
      'href',
      '/verify-email/resend',
    );
  });
});

describe('safeNext', () => {
  it.each([
    ['/journal?x=1', '/journal?x=1'],
    ['//evil.example', '/'],
    ['https://evil.example', '/'],
    [null, '/'],
  ])('maps %s to %s', (input, expected) => {
    expect(safeNext(input)).toBe(expected);
  });
});
