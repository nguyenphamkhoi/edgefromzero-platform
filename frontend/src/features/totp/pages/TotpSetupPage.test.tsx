import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import axios from 'axios';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAuthStore } from '../../../shared/auth/authStore';
import { fakeToken } from '../../../test/fakeToken';
import { TotpSetupPage } from './TotpSetupPage';

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/account/totp-setup']}>
        <Routes>
          <Route path="/account/totp-setup" element={<TotpSetupPage />} />
          <Route path="/account/security" element={<p>Security page</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const off = { data: { enabled: false, recoveryCodesLeft: 0 } };
const secret = 'ABCDEFGHIJKLMNOP';
const setup = { data: { secret, otpauthUrl: `otpauth://totp/EdgeFromZero:ann?secret=${secret}` } };
const codes = ['AAAAA-BBBBB', 'CCCCC-DDDDD'];

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.getState().clear();
});

describe('TotpSetupPage', () => {
  it('sets the page title when it renders', () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(off);
    renderPage();

    expect(document.title).toBe('Set up two-factor authentication · EdgeFromZero');
  });

  it('says it is already on when two-factor authentication is enabled', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { enabled: true, recoveryCodesLeft: 4 } });
    renderPage();

    expect(await screen.findByText('Two-factor authentication is already on.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Start setup' })).not.toBeInTheDocument();
  });

  it('shows the grouped secret and the app link, then the recovery codes after a right code', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(off);
    const post = vi
      .spyOn(apiClient, 'post')
      .mockImplementation((url: string) =>
        Promise.resolve(url.endsWith('/setup') ? setup : { data: { recoveryCodes: codes } }),
      );
    const refresh = vi
      .spyOn(axios, 'post')
      .mockResolvedValue({ data: { accessToken: fakeToken({ sub: 'u1', roles: ['ADMIN'], mfa: true }) } });
    renderPage();
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Start setup' }));
    expect(await screen.findByLabelText('Secret')).toHaveTextContent('ABCD EFGH IJKL MNOP');
    expect(screen.getByRole('link', { name: 'Open in authenticator app' })).toHaveAttribute(
      'href',
      `otpauth://totp/EdgeFromZero:ann?secret=${secret}`,
    );
    await user.type(screen.getByLabelText('Code from the app'), '123456');
    await user.click(screen.getByRole('button', { name: 'Turn on' }));

    expect(await screen.findByText('AAAAA-BBBBB')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/me/totp/confirm', { code: '123456' });
    expect(refresh).toHaveBeenCalled();
    expect(useAuthStore.getState().user?.mfa).toBe(true);
    expect(screen.getByRole('button', { name: 'Done' })).toBeDisabled();
    await user.click(screen.getByRole('checkbox', { name: 'I saved them' }));
    await user.click(screen.getByRole('button', { name: 'Done' }));
    expect(await screen.findByText('Security page')).toBeInTheDocument();
  });

  it('sends the current password with the setup request when one is typed', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(off);
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue(setup);
    renderPage();
    const user = userEvent.setup();

    await user.type(await screen.findByLabelText('Current password'), 'my-passphrase');
    await user.click(screen.getByRole('button', { name: 'Start setup' }));

    expect(await screen.findByLabelText('Secret')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/me/totp/setup', { password: 'my-passphrase' });
  });

  it('sends an empty body when no password is typed, for an account that signs in with a provider', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(off);
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue(setup);
    renderPage();
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Start setup' }));

    expect(await screen.findByLabelText('Secret')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/me/totp/setup', {});
  });

  it('shows the wrong-password message and no secret when the server refuses the password', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(off);
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(400, 'CURRENT_PASSWORD_INVALID', errorMessage('CURRENT_PASSWORD_INVALID')),
    );
    renderPage();
    const user = userEvent.setup();

    await user.type(await screen.findByLabelText('Current password'), 'wrong');
    await user.click(screen.getByRole('button', { name: 'Start setup' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('The current password is not correct.');
    expect(screen.queryByLabelText('Secret')).not.toBeInTheDocument();
  });

  it('shows a field message and sends no confirm when the code is not 6 digits', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(off);
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue(setup);
    renderPage();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Start setup' }));

    await user.type(await screen.findByLabelText('Code from the app'), '12');
    await user.click(screen.getByRole('button', { name: 'Turn on' }));

    expect(await screen.findByText('Enter the 6-digit code from your authenticator app.')).toBeInTheDocument();
    expect(post).toHaveBeenCalledTimes(1);
  });

  it('shows the invalid-code message when the server refuses the code', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(off);
    vi.spyOn(apiClient, 'post').mockImplementation((url: string) =>
      url.endsWith('/setup')
        ? Promise.resolve(setup)
        : Promise.reject(new ApiError(400, 'MFA_CODE_INVALID', errorMessage('MFA_CODE_INVALID'))),
    );
    renderPage();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Start setup' }));

    await user.type(await screen.findByLabelText('Code from the app'), '123456');
    await user.click(screen.getByRole('button', { name: 'Turn on' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('That code is not valid.');
  });
});
