import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore, type AuthUser } from '../../../shared/auth/authStore';
import { MemberPage } from './MemberPage';

// FRM-13's activity tabs have their own tests; these tests answer every request with the profile.
vi.mock('../../forum/activity/components/MemberActivityTabs', () => ({ MemberActivityTabs: () => null }));

const bob = {
  id: 'u2',
  handle: 'bob',
  displayName: 'Bob',
  avatarUrl: null,
  bio: null,
  websiteUrl: null,
  joinedAt: '2026-01-05T00:00:00Z',
  trustLevel: 1,
  roles: ['MEMBER'],
};

function signIn(id: string) {
  const user: AuthUser = {
    id,
    handle: 'x',
    displayName: 'X',
    roles: ['MEMBER'],
    perms: ['FORUM_PARTICIPATE'],
    mfa: false,
  };
  useAuthStore.setState({ user });
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/members/bob']}>
        <Routes>
          <Route path="members/:handle" element={<MemberPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('MemberPage report', () => {
  it('reports the member by id when another member chooses Report', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: bob });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { id: 'rep1' } });
    signIn('u1');
    renderPage();

    await userEvent.click(await screen.findByRole('button', { name: 'Report' }));
    await screen.findByRole('dialog', { name: 'Report @bob' });
    await userEvent.click(screen.getByRole('radio', { name: 'Abuse' }));
    await userEvent.click(screen.getByRole('button', { name: 'Send report' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/forum/reports', {
        targetType: 'MEMBER',
        targetId: 'u2',
        reason: 'ABUSE',
        text: undefined,
      }),
    );
  });

  it('offers no Report when the member views their own page', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: bob });
    signIn('u2');
    renderPage();

    expect(await screen.findByRole('heading', { name: 'Bob' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Report' })).not.toBeInTheDocument();
  });
});
