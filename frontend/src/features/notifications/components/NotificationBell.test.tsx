import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { NotificationPage } from '../types';
import { NotificationBell } from './NotificationBell';

const member = { id: 'u1', handle: 'trader', displayName: 'Trader', roles: ['MEMBER'], perms: [], mfa: false };

const latest: NotificationPage = {
  page: 0,
  size: 10,
  total: 2,
  items: [
    {
      id: 'n1',
      type: 'MENTION',
      title: '<b>@trader</b> mentioned you in "Position sizing"',
      link: '/forum/t/7#r12',
      read: false,
      createdAt: '2026-12-11T10:00:00Z',
    },
    {
      id: 'n2',
      type: 'ANSWER_ACCEPTED',
      title: 'Your answer was accepted',
      link: '/forum/t/3',
      read: true,
      createdAt: '2026-12-10T10:00:00Z',
    },
  ],
};

function Where() {
  const { pathname, hash } = useLocation();
  return <div>at {pathname + hash}</div>;
}

function mockGet(count: number) {
  return vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    if (url.endsWith('/unread-count')) return Promise.resolve({ data: { count } });
    return Promise.resolve({ data: latest });
  });
}

function renderBell() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/']}>
        <NotificationBell />
        <Routes>
          <Route path="*" element={<Where />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('NotificationBell', () => {
  it('renders nothing and asks the server nothing when the visitor is a guest', () => {
    const get = vi.spyOn(apiClient, 'get');

    renderBell();

    expect(screen.queryByRole('button', { name: /notifications/i })).not.toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });

  it('shows the unread count on the badge when the member has unread rows', async () => {
    useAuthStore.setState({ user: member });
    const get = mockGet(3);

    renderBell();

    expect(await screen.findByRole('button', { name: 'Notifications, 3 unread' })).toBeInTheDocument();
    expect(screen.getByText('3')).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/me/notifications/unread-count');
  });

  it('shows 99+ when the count is above 99', async () => {
    useAuthStore.setState({ user: member });
    mockGet(150);

    renderBell();

    expect(await screen.findByRole('button', { name: 'Notifications, more than 99 unread' })).toBeInTheDocument();
    expect(screen.getByText('99+')).toBeInTheDocument();
  });

  it('lists the latest rows as plain text when the menu is opened', async () => {
    useAuthStore.setState({ user: member });
    const get = mockGet(1);
    const user = userEvent.setup();
    renderBell();

    const bell = await screen.findByRole('button', { name: 'Notifications, 1 unread' });
    await user.click(bell);

    expect(bell).toHaveAttribute('aria-expanded', 'true');
    const row = await screen.findByText('<b>@trader</b> mentioned you in "Position sizing"');
    expect(row.querySelector('b')).toBeNull();
    expect(screen.getByText('Your answer was accepted')).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/me/notifications', { params: { page: 0, size: 10 } });
  });

  it('marks an unread row read and follows its link when the row is clicked', async () => {
    useAuthStore.setState({ user: member });
    const get = mockGet(1);
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 204 });
    const user = userEvent.setup();
    renderBell();
    await user.click(await screen.findByRole('button', { name: 'Notifications, 1 unread' }));

    await user.click(await screen.findByText(/mentioned you/));

    expect(post).toHaveBeenCalledWith('/api/v1/me/notifications/n1/read');
    expect(await screen.findByText('at /forum/t/7#r12')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Notifications' })).not.toBeInTheDocument();
    await waitFor(() =>
      expect(get.mock.calls.filter(([url]) => url.endsWith('/unread-count')).length).toBeGreaterThan(1),
    );
  });

  it('follows the link without a request when the row is already read', async () => {
    useAuthStore.setState({ user: member });
    mockGet(1);
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderBell();
    await user.click(await screen.findByRole('button', { name: 'Notifications, 1 unread' }));

    await user.click(await screen.findByText('Your answer was accepted'));

    expect(await screen.findByText('at /forum/t/3')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('still follows the link and refreshes the count when the row is gone (404)', async () => {
    useAuthStore.setState({ user: member });
    const get = mockGet(1);
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(404, 'NOT_FOUND', 'We could not find what you asked for.'),
    );
    const user = userEvent.setup();
    renderBell();
    await user.click(await screen.findByRole('button', { name: 'Notifications, 1 unread' }));

    await user.click(await screen.findByText(/mentioned you/));

    expect(await screen.findByText('at /forum/t/7#r12')).toBeInTheDocument();
    await waitFor(() =>
      expect(get.mock.calls.filter(([url]) => url.endsWith('/unread-count')).length).toBeGreaterThan(1),
    );
  });

  it('marks all read and fetches the count again when "Mark all as read" is pressed', async () => {
    useAuthStore.setState({ user: member });
    let count = 2;
    vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
      Promise.resolve({ data: url.endsWith('/unread-count') ? { count } : latest }),
    );
    const post = vi.spyOn(apiClient, 'post').mockImplementation(() => {
      count = 0;
      return Promise.resolve({ data: { marked: 2 } });
    });
    const user = userEvent.setup();
    renderBell();
    await user.click(await screen.findByRole('button', { name: 'Notifications, 2 unread' }));

    await user.click(await screen.findByRole('button', { name: 'Mark all as read' }));

    expect(post).toHaveBeenCalledWith('/api/v1/me/notifications/read-all');
    expect(await screen.findByRole('button', { name: 'Notifications' })).toBeInTheDocument();
  });

  it('closes the menu and returns the focus to the bell when Escape is pressed', async () => {
    useAuthStore.setState({ user: member });
    mockGet(1);
    const user = userEvent.setup();
    renderBell();
    const bell = await screen.findByRole('button', { name: 'Notifications, 1 unread' });
    await user.click(bell);
    await screen.findByRole('region', { name: 'Notifications' });

    await user.tab();
    await user.keyboard('{Escape}');

    expect(screen.queryByRole('region', { name: 'Notifications' })).not.toBeInTheDocument();
    expect(bell).toHaveFocus();
    expect(bell).toHaveAttribute('aria-expanded', 'false');
  });

  it('closes the menu when "See all" is followed', async () => {
    useAuthStore.setState({ user: member });
    mockGet(0);
    const user = userEvent.setup();
    renderBell();
    await user.click(await screen.findByRole('button', { name: 'Notifications' }));

    await user.click(screen.getByRole('link', { name: 'See all' }));

    expect(await screen.findByText('at /account/notifications')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Notifications' })).not.toBeInTheDocument();
  });
});
