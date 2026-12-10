import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { fakeToken } from '../../../test/fakeToken';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { queryClient } from '../../../shared/api/queryClient';
import { useAuthStore } from '../../../shared/auth/authStore';
import { SessionsList } from './SessionsList';

const current = {
  id: 's1',
  device: 'Chrome on Windows',
  ip: '203.0.113.9',
  createdAt: '2026-12-01T08:00:00Z',
  lastUsedAt: '2026-12-10T23:30:00Z',
  current: true,
};
const other = {
  id: 's2',
  device: 'Safari on iOS',
  ip: null,
  createdAt: '2026-11-20T08:00:00Z',
  lastUsedAt: '2026-12-09T08:00:00Z',
  current: false,
};

function mockGet(sessions: unknown[], timeZone = 'UTC') {
  return vi
    .spyOn(apiClient, 'get')
    .mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/api/v1/me/sessions' ? sessions : { timeZone } }),
    );
}

function renderList() {
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/account/security']}>
        <Routes>
          <Route path="/account/security" element={<SessionsList />} />
          <Route path="/" element={<p>Home</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('SessionsList', () => {
  beforeEach(() => {
    queryClient.clear();
    useAuthStore.getState().setSession(fakeToken({ sub: 'u1' }));
  });

  it('lists the devices with the This device tag and the last use in the member time zone when the sessions load', async () => {
    mockGet([current, other], 'Asia/Ho_Chi_Minh');

    renderList();

    await screen.findByText('Chrome on Windows');
    const items = screen.getAllByRole('listitem');
    expect(items).toHaveLength(2);
    expect(within(items[0]!).getByText('Chrome on Windows')).toBeInTheDocument();
    expect(within(items[0]!).getByText('This device')).toBeInTheDocument();
    expect(within(items[0]!).getByText(/IP 203\.0\.113\.9/)).toBeInTheDocument();
    // 23:30 UTC is 06:30 the next day in Ho Chi Minh City (UTC+7).
    expect(within(items[0]!).getByText(/11 Dec 2026, 06:30/)).toBeInTheDocument();
    expect(within(items[1]!).getByText('Safari on iOS')).toBeInTheDocument();
    expect(within(items[1]!).queryByText('This device')).not.toBeInTheDocument();
  });

  it('asks for confirmation and sends nothing when the member cancels', async () => {
    mockGet([current, other]);
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ status: 204 });
    renderList();

    await userEvent.click(await screen.findByRole('button', { name: 'End session on Safari on iOS' }));
    expect(await screen.findByText(/Safari on iOS will be logged out/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));

    expect(del).not.toHaveBeenCalled();
  });

  it('deletes the session and reloads the list when the member confirms another device', async () => {
    const get = mockGet([current, other]);
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ status: 204 });
    renderList();

    await userEvent.click(await screen.findByRole('button', { name: 'End session on Safari on iOS' }));
    const buttons = await screen.findAllByRole('button', { name: 'End session' });
    get.mockClear();
    await userEvent.click(buttons[buttons.length - 1]!);

    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/v1/me/sessions/s2', { withCredentials: true }));
    await waitFor(() => expect(get).toHaveBeenCalledWith('/api/v1/me/sessions'));
    expect(useAuthStore.getState().accessToken).not.toBeNull();
  });

  it('logs out and goes home when the member ends the current session', async () => {
    mockGet([current, other]);
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ status: 204 });
    renderList();

    await userEvent.click(await screen.findByRole('button', { name: 'End session on Chrome on Windows' }));
    expect(await screen.findByText(/You will be logged out here/)).toBeInTheDocument();
    const buttons = await screen.findAllByRole('button', { name: 'End session' });
    await userEvent.click(buttons[buttons.length - 1]!);

    expect(await screen.findByText('Home')).toBeInTheDocument();
    expect(del).toHaveBeenCalledWith('/api/v1/me/sessions/s1', { withCredentials: true });
    expect(useAuthStore.getState().accessToken).toBeNull();
  });

  it('shows the server message and keeps the row when the revoke is refused', async () => {
    mockGet([current, other]);
    vi.spyOn(apiClient, 'delete').mockRejectedValue(
      new ApiError(404, 'NOT_FOUND', 'Session not found.', [], undefined),
    );
    renderList();

    await userEvent.click(await screen.findByRole('button', { name: 'End session on Safari on iOS' }));
    const buttons = await screen.findAllByRole('button', { name: 'End session' });
    await userEvent.click(buttons[buttons.length - 1]!);

    expect(await screen.findByText('Session not found.')).toBeInTheDocument();
    expect(screen.getAllByRole('listitem')).toHaveLength(2);
  });

  it('shows an error when the list cannot be loaded', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', 'Server trouble', [], undefined));

    renderList();

    expect(await screen.findByText('Server trouble')).toBeInTheDocument();
  });
});
