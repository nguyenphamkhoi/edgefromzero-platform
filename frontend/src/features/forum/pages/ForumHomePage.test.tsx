import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import type { ForumCategory } from '../types';
import { ForumHomePage } from './ForumHomePage';

const categories: ForumCategory[] = [
  {
    id: 'c1',
    slug: 'blog-discussions',
    name: 'Blog discussions',
    description: 'One thread for each blog post.',
    colour: '#2563eb',
    whoCanStart: 'STAFF',
    qaMode: false,
    system: true,
    threadCount: 1,
    latest: { number: 7, slug: 'position-sizing', title: 'Position sizing', lastReplyAt: '2026-12-11T10:00:00Z' },
  },
  {
    id: 'c2',
    slug: 'questions',
    name: 'Questions',
    colour: '#16a34a',
    whoCanStart: 'EVERYONE',
    qaMode: true,
    system: false,
    threadCount: 0,
  },
];

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ForumHomePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('ForumHomePage', () => {
  it('shows one card per category with its counts, Q&A badge and latest thread when the list loads', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: categories });

    renderPage();

    expect(await screen.findByRole('link', { name: 'Blog discussions' })).toHaveAttribute(
      'href',
      '/forum/c/blog-discussions',
    );
    expect(screen.getByText('One thread for each blog post.')).toBeInTheDocument();
    expect(screen.getByText('1 thread')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Position sizing' })).toHaveAttribute('href', '/forum/t/7/position-sizing');
    expect(screen.getByRole('link', { name: 'Questions' })).toBeInTheDocument();
    expect(screen.getByText('0 threads')).toBeInTheDocument();
    expect(screen.getByText('No threads yet.')).toBeInTheDocument();
    expect(screen.getAllByText('Q&A')).toHaveLength(1);
    expect(document.title).toBe('Forum · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/categories');
  });

  it('shows the empty state when there is no category', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });

    renderPage();

    expect(await screen.findByText('No categories yet.')).toBeInTheDocument();
  });
});
