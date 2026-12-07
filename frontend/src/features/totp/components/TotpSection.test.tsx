import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAuthStore } from '../../../shared/auth/authStore';
import { TotpSection } from './TotpSection';

function renderSection() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <TotpSection />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const on = { data: { enabled: true, confirmedAt: '2026-12-07T10:00:00Z', recoveryCodesLeft: 7 } };

function signIn(roles: string[]) {
  useAuthStore.setState({
    user: { id: 'u1', handle: 'h', displayName: 'H', roles, perms: [], mfa: true },
    ready: true,
  });
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null, ready: false });
});

describe('TotpSection', () => {
  it('offers the setup when two-factor authentication is off', async () => {
    signIn(['MEMBER']);
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { enabled: false, recoveryCodesLeft: 0 } });
    renderSection();

    expect(await screen.findByRole('link', { name: 'Set up two-factor authentication' })).toHaveAttribute(
      'href',
      '/account/totp-setup',
    );
  });

  it('turns it off with a code when the member has no staff role', async () => {
    signIn(['MEMBER']);
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue(on);
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ status: 204 });
    renderSection();
    const user = userEvent.setup();
    expect(await screen.findByText(/Recovery codes left: 7/)).toBeInTheDocument();

    get.mockResolvedValue({ data: { enabled: false, recoveryCodesLeft: 0 } });
    await user.click(screen.getByRole('button', { name: 'Turn off' }));
    await user.type(screen.getByLabelText('Code or recovery code'), 'abcde-fg234');
    await user.click(screen.getByRole('button', { name: 'Turn off' }));

    expect(del).toHaveBeenCalledWith('/api/v1/me/totp', { data: { code: 'ABCDE-FG234' } });
    expect(await screen.findByRole('link', { name: 'Set up two-factor authentication' })).toBeInTheDocument();
  });

  it('shows the server message when the code is wrong', async () => {
    signIn(['MEMBER']);
    vi.spyOn(apiClient, 'get').mockResolvedValue(on);
    vi.spyOn(apiClient, 'delete').mockRejectedValue(
      new ApiError(400, 'MFA_CODE_INVALID', errorMessage('MFA_CODE_INVALID')),
    );
    renderSection();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Turn off' }));

    await user.type(screen.getByLabelText('Code or recovery code'), '123456');
    await user.click(screen.getByRole('button', { name: 'Turn off' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('That code is not valid.');
  });

  it('offers no way to turn it off when the account is staff', async () => {
    signIn(['MODERATOR']);
    vi.spyOn(apiClient, 'get').mockResolvedValue(on);
    renderSection();

    expect(await screen.findByText('Two-factor authentication is required for staff accounts.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Turn off' })).not.toBeInTheDocument();
  });
});
