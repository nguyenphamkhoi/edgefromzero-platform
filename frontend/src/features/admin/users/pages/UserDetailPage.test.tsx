import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { UserDetail } from '../types';
import { UserDetailPage } from './UserDetailPage';

const admin = {
  id: 'u1',
  handle: 'root',
  displayName: 'Root',
  roles: ['ADMIN'],
  perms: ['USER_MANAGE', 'ROLE_ASSIGN', 'USER_BAN', 'USER_MUTE'],
  mfa: true,
};

const detail: UserDetail = {
  id: 'u2',
  email: 'bob@example.com',
  handle: 'bob',
  displayName: 'Bob Builder',
  roles: ['MEMBER'],
  status: 'ACTIVE',
  banned: false,
  muted: false,
  createdAt: '2026-12-01T10:00:00Z',
  emailVerifiedAt: '2026-12-01T10:05:00Z',
  sessions: [{ id: 's1', device: 'Chrome on Windows', ip: '203.0.113.9', lastUsedAt: '2026-12-02T10:00:00Z' }],
  oauthLinks: [],
  totpEnabled: true,
  sanctions: [
    {
      id: 'x1',
      kind: 'MUTE',
      reason: 'Spam in the forum',
      issuedBy: 'root',
      issuedAt: '2026-11-01T10:00:00Z',
      liftedAt: '2026-11-02T10:00:00Z',
      liftedBy: 'root',
      active: false,
    },
  ],
  trustLevel: 1,
  trustLevelLocked: false,
};

function renderPage(data: UserDetail = detail) {
  vi.spyOn(apiClient, 'get').mockResolvedValue({ data });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/admin/users/u2']}>
        <Routes>
          <Route path="/admin/users/:id" element={<UserDetailPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

/** Picks an option of an antd select by its label. */
async function choose(selectName: string, optionLabel: string) {
  fireEvent.mouseDown(await screen.findByRole('combobox', { name: selectName }));
  const option = (await screen.findAllByTitle(optionLabel)).at(-1);
  if (!option) throw new Error(`No option ${optionLabel}`);
  fireEvent.click(option);
}

async function openTab(name: string) {
  await userEvent.click(await screen.findByRole('tab', { name }));
}

/** The confirm button of the open dialog: the last button carrying this name. */
async function confirm(name: string) {
  const buttons = await screen.findAllByRole('button', { name });
  await userEvent.click(buttons[buttons.length - 1]!);
}

function refused(code: string) {
  return new ApiError(409, code, errorMessage(code));
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('UserDetailPage', () => {
  it('shows the header, the roles and the sessions when the account loads', async () => {
    renderPage();

    expect(await screen.findByText('@bob')).toBeInTheDocument();
    expect(screen.getByText(/bob@example.com/)).toBeInTheDocument();
    expect(screen.getByText('MEMBER')).toBeInTheDocument();
    expect(document.title).toBe('@bob · EdgeFromZero');

    await openTab('Sessions');
    expect(await screen.findByText('Chrome on Windows')).toBeInTheDocument();
    expect(screen.getByText('203.0.113.9')).toBeInTheDocument();
  });

  it('shows the sanction history and the banned flag when the account is banned', async () => {
    renderPage({ ...detail, banned: true });

    expect(await screen.findByText('This account is banned.')).toBeInTheDocument();
    await openTab('Sanctions');
    expect(await screen.findByText('Spam in the forum')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Unban' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Ban' })).toBeNull();
  });

  it('sends the chosen roles when the roles dialog is saved', async () => {
    renderPage();
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: {} });
    await userEvent.click(await screen.findByRole('button', { name: 'Change roles' }));

    await userEvent.click(await screen.findByRole('checkbox', { name: 'AUTHOR' }));
    await userEvent.click(screen.getByRole('button', { name: 'Save roles' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/admin/users/u2/roles', { roles: ['AUTHOR', 'MEMBER'] }),
    );
  });

  it('shows the last-administrator message when the server refuses the role change', async () => {
    renderPage({ ...detail, roles: ['MEMBER', 'ADMIN'] });
    vi.spyOn(apiClient, 'put').mockRejectedValue(refused('LAST_ADMINISTRATOR'));
    await userEvent.click(await screen.findByRole('button', { name: 'Change roles' }));

    await userEvent.click(await screen.findByRole('checkbox', { name: 'ADMIN' }));
    await userEvent.click(screen.getByRole('button', { name: 'Save roles' }));

    expect(await screen.findByText(errorMessage('LAST_ADMINISTRATOR'))).toBeInTheDocument();
  });

  it('revokes every session after the confirmation', async () => {
    renderPage();
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ data: undefined });
    await openTab('Sessions');

    await userEvent.click(await screen.findByRole('button', { name: 'Revoke all sessions' }));
    expect(del).not.toHaveBeenCalled();
    await confirm('Revoke all sessions');

    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/v1/admin/users/u2/sessions'));
  });

  it('resets two-factor authentication after the confirmation and shows a refusal in the dialog', async () => {
    renderPage();
    const del = vi.spyOn(apiClient, 'delete').mockRejectedValue(refused('TOTP_NOT_ENABLED'));
    await openTab('Logins and TOTP');

    await userEvent.click(await screen.findByRole('button', { name: 'Reset two-factor authentication' }));
    await confirm('Reset two-factor authentication');

    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/v1/admin/users/u2/totp'));
    expect(await screen.findByText(errorMessage('TOTP_NOT_ENABLED'))).toBeInTheDocument();
  });

  it('disables the TOTP reset when two-factor authentication is off and the resend when the email is verified', async () => {
    renderPage({ ...detail, totpEnabled: false });
    await openTab('Logins and TOTP');

    expect(await screen.findByRole('button', { name: 'Reset two-factor authentication' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Resend verification email' })).toBeDisabled();
  });

  it('resends the verification email when the address is not verified', async () => {
    renderPage({ ...detail, emailVerifiedAt: undefined, status: 'PENDING_VERIFICATION' });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
    await openTab('Logins and TOTP');

    await userEvent.click(await screen.findByRole('button', { name: 'Resend verification email' }));
    await confirm('Resend verification email');

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/admin/users/u2/verification-email'));
  });

  it('asks for a reason and bans without an end date when "Until further notice" is chosen', async () => {
    renderPage();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: {} });
    await openTab('Sanctions');
    await userEvent.click(await screen.findByRole('button', { name: 'Ban' }));
    const dialog = await screen.findByRole('dialog');

    await userEvent.click(within(dialog).getByRole('button', { name: 'Ban account' }));
    expect(await within(dialog).findByText('Give a reason of at least 3 characters.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();

    await userEvent.type(within(dialog).getByLabelText('Reason'), 'Repeated abuse');
    await userEvent.click(within(dialog).getByRole('checkbox', { name: 'Until further notice' }));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Ban account' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/admin/users/u2/ban', { reason: 'Repeated abuse', until: undefined }),
    );
  });

  it('refuses a mute without an end date before calling the server', async () => {
    renderPage();
    const post = vi.spyOn(apiClient, 'post');
    await openTab('Sanctions');
    await userEvent.click(await screen.findByRole('button', { name: 'Mute' }));
    const dialog = await screen.findByRole('dialog');

    await userEvent.type(within(dialog).getByLabelText('Reason'), 'Off-topic posts');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Mute account' }));

    expect(await within(dialog).findByText('Choose an end date for the mute.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('shows the already-banned message in the ban dialog when the server refuses', async () => {
    renderPage();
    vi.spyOn(apiClient, 'post').mockRejectedValue(refused('ALREADY_BANNED'));
    await openTab('Sanctions');
    await userEvent.click(await screen.findByRole('button', { name: 'Ban' }));
    const dialog = await screen.findByRole('dialog');

    await userEvent.type(within(dialog).getByLabelText('Reason'), 'Repeated abuse');
    await userEvent.click(within(dialog).getByRole('checkbox', { name: 'Until further notice' }));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Ban account' }));

    expect(await within(dialog).findByText(errorMessage('ALREADY_BANNED'))).toBeInTheDocument();
  });

  it('lifts a ban after the confirmation', async () => {
    renderPage({ ...detail, banned: true });
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ data: undefined });
    await openTab('Sanctions');

    await userEvent.click(await screen.findByRole('button', { name: 'Unban' }));
    await confirm('Unban');

    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/v1/admin/users/u2/ban'));
  });

  it('saves the chosen level and lock and shows the answer when the trust level card is saved', async () => {
    renderPage();
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { trustLevel: 2, trustLevelLocked: true } });
    const card = await screen.findByText('Trust level', { selector: '.ant-card-head-title' });
    expect(card).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save trust level' })).toBeDisabled();

    await choose('Level', 'Trust level 2');
    await userEvent.click(screen.getByRole('switch', { name: 'Locked' }));
    await userEvent.click(screen.getByRole('button', { name: 'Save trust level' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/admin/users/u2/trust-level', { level: 2, locked: true }),
    );
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('forces the lock on and asks for a confirmation before saving when level 3 is chosen', async () => {
    renderPage();
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { trustLevel: 3, trustLevelLocked: true } });

    await choose('Level', 'Trust level 3');
    const toggle = screen.getByRole('switch', { name: 'Locked' });
    expect(toggle).toBeChecked();
    expect(toggle).toBeDisabled();
    await userEvent.click(screen.getByRole('button', { name: 'Save trust level' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/always locked/)).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Set trust level 3' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/admin/users/u2/trust-level', { level: 3, locked: true }),
    );
  });

  it('saves nothing when the level 3 confirmation is cancelled', async () => {
    renderPage();
    const put = vi.spyOn(apiClient, 'put');

    await choose('Level', 'Trust level 3');
    await userEvent.click(screen.getByRole('button', { name: 'Save trust level' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));

    expect(put).not.toHaveBeenCalled();
  });

  it.each([
    [400, 'VALIDATION_FAILED'],
    [404, 'NOT_FOUND'],
    [403, 'MFA_REQUIRED'],
  ])('shows the mapped error text when the trust level save answers %i %s', async (status, code) => {
    renderPage();
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(status, code, errorMessage(code)));

    await choose('Level', 'Trust level 0');
    await userEvent.click(screen.getByRole('button', { name: 'Save trust level' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(errorMessage(code));
  });

  it('shows the mapped error text in the dialog when the level 3 save is refused', async () => {
    renderPage();
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(404, 'NOT_FOUND', errorMessage('NOT_FOUND')));

    await choose('Level', 'Trust level 3');
    await userEvent.click(screen.getByRole('button', { name: 'Save trust level' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Set trust level 3' }));

    expect(await within(dialog).findByText(errorMessage('NOT_FOUND'))).toBeInTheDocument();
  });

  it('shows an error when the account cannot be loaded', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', errorMessage('NOT_FOUND')));
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={['/admin/users/zz']}>
          <Routes>
            <Route path="/admin/users/:id" element={<UserDetailPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );

    expect(await screen.findByText(errorMessage('NOT_FOUND'))).toBeInTheDocument();
  });

  it('shows nothing and sends no request when the member lacks USER_MANAGE', () => {
    useAuthStore.setState({ user: { ...admin, perms: [] } });
    renderPage();

    expect(screen.getByText('You may not manage users.')).toBeInTheDocument();
    expect(apiClient.get).not.toHaveBeenCalled();
  });
});
