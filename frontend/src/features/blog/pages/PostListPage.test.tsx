import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { TITLE_SUFFIX } from '../../../shared/hooks/usePageTitle';
import type { PostSummary, PostSummaryPage } from '../types';
import { HomePage } from './HomePage';
import { PostListPage } from './PostListPage';

function summary(slug: string): PostSummary {
  return {
    slug,
    title: `Title ${slug}`,
    displayTitle: `Title ${slug}`,
    kind: 'article',
    excerpt: 'An excerpt that is long enough to pass the fifty character rule.',
    coverUrl: null,
    coverAlt: null,
    topics: [{ slug: 'risk', name: 'Risk' }],
    publishedAt: '2026-12-01T10:00:00Z',
    readingMinutes: 3,
  };
}

function page(slugs: string[], total: number, size: number): PostSummaryPage {
  return { items: slugs.map(summary), page: 0, size, total };
}

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route index element={<HomePage />} />
          <Route path="posts" element={<PostListPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('PostListPage', () => {
  it('lists the posts with links to their slash addresses and a pager when there is more than one page', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page(['one', 'two'], 45, 20) });

    renderAt('/posts/?page=2');

    expect(await screen.findByRole('link', { name: 'Title one' })).toHaveAttribute('href', '/posts/one/');
    expect(get).toHaveBeenCalledWith('/api/v1/public/posts', { params: { page: 1, size: 20 } });
    expect(document.title).toBe('All posts' + TITLE_SUFFIX);
    expect(screen.getByTitle('3')).toBeInTheDocument();
    expect(screen.getAllByText(/3 min read/)).toHaveLength(2);
  });

  it('shows the empty state when no post is published', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page([], 0, 20) });

    renderAt('/posts/');

    expect(await screen.findByText('No posts yet.')).toBeInTheDocument();
  });
});

describe('HomePage', () => {
  it('shows the five newest posts and links to the latest and to all posts when posts exist', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page(['a', 'b', 'c', 'd', 'e'], 9, 5) });

    renderAt('/');

    expect(await screen.findByRole('link', { name: 'Read the latest →' })).toHaveAttribute('href', '/posts/a/');
    expect(get).toHaveBeenCalledWith('/api/v1/public/posts', { params: { page: 0, size: 5 } });
    expect(screen.getAllByRole('article')).toHaveLength(5);
    expect(screen.getByRole('link', { name: 'All posts' })).toHaveAttribute('href', '/posts/');
  });
});
