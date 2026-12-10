import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { fakeToken } from '../../../test/fakeToken';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { queryClient } from '../../../shared/api/queryClient';
import { useAuthStore } from '../../../shared/auth/authStore';
import { LinkedLogins } from './LinkedLogins';

function mockGet(links: unknown[]) {
  return vi
    .spyOn(apiClient, 'get')
    .mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/api/v1/me/oauth-links' ? links : { timeZone: 'UTC' } }),
    );
}

function renderSection() {
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <LinkedLogins />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

async function confirmUnlink() {
  const buttons = await screen.findAllByRole('button', { name: 'Unlink' });
  await userEvent.click(buttons[buttons.length - 1]!);
}

afterEach(() => vi.restoreAllMocks());

describe('LinkedLogins', () => {
  beforeEach(() => {
    queryClient.clear();
    useAuthStore.getState().setSession(fakeToken({ sub: 'u1' }));
  });

  it('lists the linked providers with their link date when the member has links', async () => {
    mockGet([{ provider: 'google', linkedAt: '2026-12-01T08:00:00Z' }]);

    renderSection();

    await screen.findByText('Google');
    const item = screen.getByRole('listitem');
    expect(within(item).getByText('Google')).toBeInTheDocument();
    expect(within(item).getByText(/Linked 1 Dec 2026/)).toBeInTheDocument();
  });

  it('says nothing is linked when the list is empty', async () => {
    mockGet([]);

    renderSection();

    expect(await screen.findByText(/No Google or GitHub login is linked/)).toBeInTheDocument();
    expect(screen.queryByRole('listitem')).not.toBeInTheDocument();
  });

  it('sends nothing when the member cancels the confirmation', async () => {
    mockGet([{ provider: 'github', linkedAt: '2026-12-01T08:00:00Z' }]);
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ status: 204 });
    renderSection();

    await userEvent.click(await screen.findByRole('button', { name: 'Unlink GitHub' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Cancel' }));

    expect(del).not.toHaveBeenCalled();
  });

  it('deletes the link and reloads the list when the member confirms', async () => {
    const get = mockGet([{ provider: 'github', linkedAt: '2026-12-01T08:00:00Z' }]);
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ status: 204 });
    renderSection();

    await userEvent.click(await screen.findByRole('button', { name: 'Unlink GitHub' }));
    get.mockClear();
    await confirmUnlink();

    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/v1/me/oauth-links/github'));
    await waitFor(() => expect(get).toHaveBeenCalledWith('/api/v1/me/oauth-links'));
  });

  it('explains that a password is needed and links to setting one when the server answers PASSWORD_REQUIRED', async () => {
    mockGet([{ provider: 'google', linkedAt: '2026-12-01T08:00:00Z' }]);
    vi.spyOn(apiClient, 'delete').mockRejectedValue(
      new ApiError(
        409,
        'PASSWORD_REQUIRED',
        'Set a password first, so you can still log in after unlinking.',
        [],
        undefined,
      ),
    );
    renderSection();

    await userEvent.click(await screen.findByRole('button', { name: 'Unlink Google' }));
    await confirmUnlink();

    expect(await screen.findByText(/Set a password first/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Set a password' })).toHaveAttribute('href', '/forgot-password');
    expect(screen.getAllByRole('listitem')).toHaveLength(1);
  });
});
