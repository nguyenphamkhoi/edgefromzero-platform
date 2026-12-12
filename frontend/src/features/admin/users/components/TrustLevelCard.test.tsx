import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { UserDetail } from '../types';
import { TrustLevelCard } from './TrustLevelCard';

const user: UserDetail = {
  id: 'u2',
  email: 'bob@example.com',
  handle: 'bob',
  displayName: 'Bob Builder',
  roles: ['MEMBER'],
  status: 'ACTIVE',
  banned: false,
  muted: false,
  createdAt: '2026-12-01T10:00:00Z',
  sessions: [],
  oauthLinks: [],
  totpEnabled: false,
  sanctions: [],
  trustLevel: 2,
  trustLevelLocked: true,
};

function renderCard() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <TrustLevelCard user={user} />
    </QueryClientProvider>,
  );
}

afterEach(() => useAuthStore.setState({ accessToken: null, user: null }));

describe('TrustLevelCard', () => {
  it('shows the level and the lock read only when the member lacks USER_MANAGE', () => {
    useAuthStore.setState({
      user: { id: 'u9', handle: 'mod', displayName: 'Mod', roles: ['MODERATOR'], perms: [], mfa: true },
    });

    renderCard();

    expect(screen.getByText('Trust level 2')).toBeInTheDocument();
    expect(screen.getByText(/^Locked/)).toBeInTheDocument();
    expect(screen.queryByRole('combobox')).toBeNull();
    expect(screen.queryByRole('switch')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Save trust level' })).toBeNull();
  });

  it('shows the level select and the lock toggle when the member has USER_MANAGE', () => {
    useAuthStore.setState({
      user: { id: 'u1', handle: 'root', displayName: 'Root', roles: ['ADMIN'], perms: ['USER_MANAGE'], mfa: true },
    });

    renderCard();

    expect(screen.getByRole('combobox', { name: 'Level' })).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: 'Locked' })).toBeChecked();
  });
});
