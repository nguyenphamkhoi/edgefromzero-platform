import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { fakeToken } from '../../../test/fakeToken';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { queryClient } from '../../../shared/api/queryClient';
import { useAuthStore } from '../../../shared/auth/authStore';
import { SecurityPage } from './SecurityPage';

function renderPage() {
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/account/security']}>
        <Routes>
          <Route path="/account/security" element={<SecurityPage />} />
          <Route path="/" element={<p>Home</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

async function openAndConfirm() {
  await userEvent.click(screen.getByRole('button', { name: 'Log out everywhere' }));
  const buttons = await screen.findAllByRole('button', { name: 'Log out everywhere' });
  await userEvent.click(buttons[buttons.length - 1]!);
}

const sessions = [
  {
    id: 's1',
    device: 'Chrome on Windows',
    ip: '203.0.113.9',
    createdAt: '2026-12-01T08:00:00Z',
    lastUsedAt: '2026-12-10T08:00:00Z',
    current: true,
  },
];

const totpStatus = { enabled: false, confirmedAt: null, recoveryCodesLeft: 0 };

function mockSessionList() {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
    Promise.resolve({
      data:
        url === '/api/v1/me/sessions'
          ? sessions
          : url === '/api/v1/me/oauth-links'
            ? []
            : url === '/api/v1/me/totp'
              ? totpStatus
              : { timeZone: 'UTC' },
    }),
  );
}

afterEach(() => vi.restoreAllMocks());

describe('SecurityPage', () => {
  beforeEach(() => {
    queryClient.clear();
    useAuthStore.getState().setSession(fakeToken({ sub: 'u1' }));
    mockSessionList();
  });

  it('shows the two-factor section above the signed-in sessions', async () => {
    renderPage();

    expect(await screen.findByRole('heading', { name: 'Two-factor authentication' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: "Where you're signed in" })).toBeInTheDocument();
  });

  it('asks for confirmation and does nothing when the member cancels', async () => {
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ status: 204 });
    renderPage();

    await userEvent.click(screen.getByRole('button', { name: 'Log out everywhere' }));
    expect(await screen.findByText(/Every session of your account ends/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));

    expect(del).not.toHaveBeenCalled();
    expect(useAuthStore.getState().accessToken).not.toBeNull();
  });

  it('calls the endpoint, drops the token and goes home when the member confirms', async () => {
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ status: 204 });
    renderPage();

    await openAndConfirm();

    expect(await screen.findByText('Home')).toBeInTheDocument();
    expect(del).toHaveBeenCalledWith('/api/v1/me/sessions', { withCredentials: true });
    expect(useAuthStore.getState().accessToken).toBeNull();
  });

  it('keeps the session and shows the error when the server refuses', async () => {
    vi.spyOn(apiClient, 'delete').mockRejectedValue(
      new ApiError(500, 'INTERNAL_ERROR', 'Server trouble', [], undefined),
    );
    renderPage();

    await openAndConfirm();

    expect(await screen.findByText('Server trouble')).toBeInTheDocument();
    await waitFor(() => expect(useAuthStore.getState().accessToken).not.toBeNull());
  });
});

describe('SecurityPage forms', () => {
  beforeEach(() => useAuthStore.getState().setSession(fakeToken({ sub: 'u1' })));

  async function fillPassword(current: string, next: string, again: string) {
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('Current password', { selector: '#change-password-current' }), current);
    await user.type(screen.getByLabelText('New password'), next);
    await user.type(screen.getByLabelText('Type the new password again'), again);
    await user.click(screen.getByRole('button', { name: 'Change password' }));
  }

  async function fillEmail(address: string, password: string) {
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('New email address'), address);
    await user.type(screen.getByLabelText('Current password', { selector: '#change-email-password' }), password);
    await user.click(screen.getByRole('button', { name: 'Send the link' }));
  }

  it('puts the current and new password and shows the success note when the password is changed', async () => {
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ status: 204 });
    renderPage();

    await fillPassword('old-password', 'a-long-new-passphrase', 'a-long-new-passphrase');

    expect(await screen.findByText(/Your password is changed/)).toBeInTheDocument();
    expect(put).toHaveBeenCalledWith('/api/v1/me/password', {
      currentPassword: 'old-password',
      newPassword: 'a-long-new-passphrase',
    });
  });

  it('shows a field message and sends nothing when the two new passwords differ', async () => {
    const put = vi.spyOn(apiClient, 'put');
    renderPage();

    await fillPassword('old-password', 'a-long-new-passphrase', 'something-else-entirely');

    expect(await screen.findByText('The two passwords do not match.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('marks the current password field when the server says it is wrong', async () => {
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(400, 'CURRENT_PASSWORD_INVALID', 'x'));
    renderPage();

    await fillPassword('wrong', 'a-long-new-passphrase', 'a-long-new-passphrase');

    expect(await screen.findByText('The current password is not correct.')).toBeInTheDocument();
  });

  it('offers Set a password when the account has no password', async () => {
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(409, 'PASSWORD_NOT_SET', 'x'));
    renderPage();

    await fillPassword('whatever', 'a-long-new-passphrase', 'a-long-new-passphrase');

    expect(await screen.findByRole('link', { name: 'Set a password' })).toHaveAttribute('href', '/forgot-password');
  });

  it('posts the lower-cased new address and shows the inbox note when the email change is asked', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 202 });
    renderPage();

    await fillEmail('New@Example.com', 'old-password');

    expect(await screen.findByText('Check your inbox.')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/me/email-change', {
      newEmail: 'new@example.com',
      currentPassword: 'old-password',
    });
  });

  it('shows a field message when the new address is the current one', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(400, 'EMAIL_UNCHANGED', 'x'));
    renderPage();

    await fillEmail('same@example.com', 'old-password');

    expect(await screen.findByText('That is already your email address.')).toBeInTheDocument();
  });
});
