import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { fakeToken } from '../../../test/fakeToken';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import { DeleteAccountSection } from './DeleteAccountSection';

function LoginStub() {
  const state = useLocation().state as { deletionDueAt?: string } | null;
  return <p>Login page, due {state?.deletionDueAt}</p>;
}

function renderSection() {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/account/privacy']}>
        <Routes>
          <Route path="/account/privacy" element={<DeleteAccountSection />} />
          <Route path="/login" element={<LoginStub />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

async function ask(password?: string) {
  const user = userEvent.setup();
  if (password) await user.type(screen.getByLabelText('Current password'), password);
  await user.click(screen.getByRole('button', { name: 'Delete my account' }));
  return user;
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.getState().clear();
});

describe('DeleteAccountSection', () => {
  it('explains what is deleted and kept, the grace period and the empty-password hint', () => {
    renderSection();

    expect(screen.getByRole('heading', { name: 'Delete my account' })).toBeInTheDocument();
    expect(screen.getByText(/7 days after you confirm/)).toBeInTheDocument();
    expect(screen.getByText(/Deleted member/)).toBeInTheDocument();
    expect(screen.getByText('Leave empty if you sign in only with Google or GitHub.')).toBeInTheDocument();
  });

  it('asks for a confirmation and sends nothing when the member keeps the account', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderSection();

    const user = await ask('secret-pass');
    const dialog = await screen.findByRole('dialog', { name: 'Delete your account?' });
    await user.click(within(dialog).getByRole('button', { name: 'Keep my account' }));

    expect(post).not.toHaveBeenCalled();
  });

  it('posts the password, clears the session and goes to the login page with the due date when confirmed', async () => {
    useAuthStore.getState().setSession(fakeToken({ sub: 'u1', roles: ['MEMBER'], perms: [] }));
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { deletionDueAt: '2026-12-17T10:00:00Z' } });
    renderSection();

    const user = await ask('secret-pass');
    const dialog = await screen.findByRole('dialog', { name: 'Delete your account?' });
    await user.click(within(dialog).getByRole('button', { name: 'Yes, delete my account' }));

    expect(await screen.findByText('Login page, due 2026-12-17T10:00:00Z')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/me/deletion', { password: 'secret-pass' }, { withCredentials: true });
    expect(useAuthStore.getState().accessToken).toBeNull();
  });

  it('sends an empty request when the password is left empty', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { deletionDueAt: '2026-12-17T10:00:00Z' } });
    renderSection();

    const user = await ask();
    const dialog = await screen.findByRole('dialog', { name: 'Delete your account?' });
    await user.click(within(dialog).getByRole('button', { name: 'Yes, delete my account' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/me/deletion', {}, { withCredentials: true }));
  });

  it('shows the message and keeps the session when the password is wrong', async () => {
    useAuthStore.getState().setSession(fakeToken({ sub: 'u1', roles: ['MEMBER'], perms: [] }));
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(400, 'CURRENT_PASSWORD_INVALID', 'The current password is not correct.'),
    );
    renderSection();

    const user = await ask('wrong');
    const dialog = await screen.findByRole('dialog', { name: 'Delete your account?' });
    await user.click(within(dialog).getByRole('button', { name: 'Yes, delete my account' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('The current password is not correct.');
    expect(useAuthStore.getState().accessToken).not.toBeNull();
  });

  it('tells an account without a password to log in again when its session is stale', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(
        403,
        'RECENT_LOGIN_REQUIRED',
        'Log out, log in again with Google or GitHub, then delete your account within 10 minutes.',
      ),
    );
    renderSection();

    const user = await ask();
    const dialog = await screen.findByRole('dialog', { name: 'Delete your account?' });
    await user.click(within(dialog).getByRole('button', { name: 'Yes, delete my account' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('log in again with Google or GitHub');
  });

  it('refuses a password longer than 1024 characters before any request', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderSection();

    const user = userEvent.setup();
    await user.click(screen.getByLabelText('Current password'));
    await user.paste('x'.repeat(1025));
    await user.click(screen.getByRole('button', { name: 'Delete my account' }));

    expect(await screen.findByText('Use at most 1024 characters.')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });
});
