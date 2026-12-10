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
      data: url === '/api/v1/me/sessions' ? sessions : url === '/api/v1/me/totp' ? totpStatus : { timeZone: 'UTC' },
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
