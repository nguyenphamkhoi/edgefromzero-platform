import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { UserPage } from '../types';
import { UsersPage } from './UsersPage';

const admin = { id: 'u1', handle: 'root', displayName: 'Root', roles: ['ADMIN'], perms: ['USER_MANAGE'], mfa: true };

const page: UserPage = {
  page: 0,
  size: 25,
  total: 1,
  items: [
    {
      id: 'u2',
      email: 'bob@example.com',
      handle: 'bob',
      displayName: 'Bob Builder',
      roles: ['MEMBER', 'AUTHOR'],
      status: 'ACTIVE',
      banned: true,
      muted: false,
      createdAt: '2026-12-01T10:00:00Z',
    },
  ],
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <UsersPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('UsersPage', () => {
  it('lists the accounts with their roles and sanction tags when the member may manage users', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });

    renderPage();

    expect(await screen.findByText('@bob')).toHaveAttribute('href', '/admin/users/u2');
    expect(screen.getByText('bob@example.com')).toBeInTheDocument();
    expect(screen.getByText('AUTHOR')).toBeInTheDocument();
    expect(screen.getByText('BANNED')).toBeInTheDocument();
    expect(document.title).toBe('Users · EdgeFromZero');
    expect(get).toHaveBeenCalledWith(
      '/api/v1/admin/users',
      expect.objectContaining({ params: expect.objectContaining({ page: 0, size: 25 }) }),
    );
  });

  it('asks the server for the filtered page when the search form is submitted', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('@bob');

    await user.type(screen.getByLabelText('Search'), 'bob');
    await user.click(screen.getByRole('button', { name: 'Search' }));

    await waitFor(() =>
      expect(get).toHaveBeenLastCalledWith(
        '/api/v1/admin/users',
        expect.objectContaining({ params: expect.objectContaining({ q: 'bob', page: 0 }) }),
      ),
    );
  });

  it('shows an error message when the request fails', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new Error('boom'));

    renderPage();

    expect(await screen.findByText('The users could not be loaded.')).toBeInTheDocument();
  });

  it('shows no table and sends no request when the member lacks USER_MANAGE', () => {
    useAuthStore.setState({ user: { ...admin, perms: [] } });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not manage users.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
