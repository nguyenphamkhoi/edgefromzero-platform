import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { PostPage } from '../types';
import { PostsPage } from './PostsPage';

const author = { id: 'u1', handle: 'ann', displayName: 'Ann', roles: ['AUTHOR'], perms: ['POST_WRITE'], mfa: true };
const admin = { ...author, perms: ['POST_WRITE', 'POST_PUBLISH'] };

const item = {
  slug: 'a-post',
  excerpt: 'x'.repeat(60),
  kind: 'gotcha' as const,
  errorText: 'ECONNRESET',
  topics: [{ slug: 'python', name: 'Python' }],
  status: 'DRAFT' as const,
  slugFrozen: false,
  createdAt: '2026-12-10T10:00:00Z',
  updatedAt: '2026-12-11T10:00:00Z',
  version: 0,
};

const page: PostPage = {
  page: 0,
  size: 25,
  total: 2,
  items: [
    {
      ...item,
      id: 'p1',
      title: 'Socket resets',
      author: { id: 'u1', handle: 'ann', displayName: 'Ann' },
      views: 12345,
    },
    { ...item, id: 'p2', title: 'Orphaned post', author: null, views: 0 },
  ],
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <PostsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('PostsPage', () => {
  it('lists my posts with their status, topics and the site for a deleted author', async () => {
    useAuthStore.setState({ user: author });
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });

    renderPage();

    expect(await screen.findByRole('link', { name: 'Socket resets' })).toHaveAttribute('href', '/admin/posts/p1');
    expect(screen.getByText('Ann')).toBeInTheDocument();
    expect(screen.getByText('EdgeFromZero')).toBeInTheDocument();
    expect(screen.getAllByText('Python')).toHaveLength(2);
    expect(screen.getAllByText('Gotcha')).toHaveLength(2);
    expect(document.title).toBe('Posts · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/posts', { params: { scope: 'mine', page: 0, size: 25 } });
    expect(screen.queryByRole('radio', { name: 'All posts' })).toBeNull();
  });

  it("shows each post's views in a Views column when the list loads", async () => {
    useAuthStore.setState({ user: author });
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });

    renderPage();

    await screen.findByText('Socket resets');
    expect(screen.getByRole('columnheader', { name: 'Views' })).toBeInTheDocument();
    expect(screen.getByText((12345).toLocaleString())).toBeInTheDocument();
    expect(screen.getByText('0')).toBeInTheDocument();
  });

  it('asks for every post when a publisher switches the scope to all', async () => {
    useAuthStore.setState({ user: admin });
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('Socket resets');

    await user.click(screen.getByText('All posts'));

    await waitFor(() =>
      expect(get).toHaveBeenLastCalledWith('/api/v1/posts', {
        params: expect.objectContaining({ scope: 'all', page: 0 }),
      }),
    );
  });

  it('asks the server for the filtered page when the filter form is submitted', async () => {
    useAuthStore.setState({ user: author });
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('Socket resets');

    await user.type(screen.getByLabelText('Search'), ' socket ');
    await user.click(screen.getByRole('button', { name: 'Filter' }));

    await waitFor(() =>
      expect(get).toHaveBeenLastCalledWith('/api/v1/posts', {
        params: expect.objectContaining({ q: 'socket', scope: 'mine', page: 0 }),
      }),
    );
  });

  it('tells the member they may not write posts when they lack POST_WRITE', () => {
    useAuthStore.setState({ user: { ...author, perms: ['USER_MANAGE'] } });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not write posts.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
