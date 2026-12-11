import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { ReviewQueuePage as QueuePage } from '../types';
import { ReviewQueuePage } from './ReviewQueuePage';

const admin = { id: 'u2', handle: 'root', displayName: 'Root', roles: ['ADMIN'], perms: ['POST_PUBLISH'], mfa: true };
const author = { ...admin, roles: ['AUTHOR'], perms: ['POST_WRITE'] };

const queue: QueuePage = {
  page: 0,
  size: 25,
  total: 2,
  items: [
    {
      id: 'p1',
      title: 'Socket resets',
      kind: 'gotcha',
      excerpt: 'x'.repeat(60),
      author: { id: 'u1', handle: 'ann', displayName: 'Ann' },
      submittedAt: '2026-12-10T08:00:00Z',
      revisionNumber: 1,
      republication: false,
    },
    {
      id: 'p2',
      title: 'Position sizing',
      kind: 'article',
      excerpt: 'y'.repeat(60),
      author: null,
      submittedAt: '2026-12-11T08:00:00Z',
      revisionNumber: 4,
      republication: true,
    },
  ],
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ReviewQueuePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('ReviewQueuePage', () => {
  it('lists the posts in review with author, kind and the republication tag when the member may publish', async () => {
    useAuthStore.setState({ user: admin });
    const get = vi
      .spyOn(apiClient, 'get')
      .mockImplementation((url: string) =>
        Promise.resolve({ data: url === '/api/v1/me' ? { timeZone: 'UTC' } : queue }),
      );

    renderPage();

    expect(await screen.findByRole('link', { name: 'Socket resets' })).toHaveAttribute('href', '/admin/review/p1');
    expect(screen.getByRole('link', { name: 'Position sizing' })).toHaveAttribute('href', '/admin/review/p2');
    expect(screen.getByText('Ann')).toBeInTheDocument();
    expect(screen.getByText('EdgeFromZero')).toBeInTheDocument();
    expect(screen.getByText('Gotcha')).toBeInTheDocument();
    expect(screen.getAllByText('Republication')).toHaveLength(1);
    expect(document.title).toBe('Review · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/admin/review-queue', { params: { page: 0, size: 25 } });
    await waitFor(() => expect(get).toHaveBeenCalledWith('/api/v1/me'));
  });

  it('shows a notice and asks for nothing when the member may not publish', () => {
    useAuthStore.setState({ user: author });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not review posts.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
