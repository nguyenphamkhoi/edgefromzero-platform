import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { TITLE_SUFFIX } from '../../../shared/hooks/usePageTitle';
import type { PostSummary, TopicPostPage } from '../types';
import { TopicPage } from './TopicPage';

function summary(slug: string, overrides: Partial<PostSummary> = {}): PostSummary {
  return {
    slug,
    title: `Title ${slug}`,
    displayTitle: `Title ${slug}`,
    kind: 'article',
    excerpt: 'An excerpt that is long enough to pass the fifty character rule.',
    coverUrl: null,
    coverAlt: null,
    topics: [
      { slug: 'risk-management', name: 'Risk Management' },
      { slug: 'python', name: 'Python' },
    ],
    publishedAt: '2026-12-01T10:00:00Z',
    readingMinutes: 3,
    ...overrides,
  };
}

function topicPage(items: PostSummary[], total: number): TopicPostPage {
  return { topic: { slug: 'risk-management', name: 'Risk Management' }, items, page: 0, size: 20, total };
}

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="topics/:slug" element={<TopicPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('TopicPage', () => {
  it('shows the topic heading, post count, posts and pager when the topic has published posts', async () => {
    const gotcha = summary('ticks', { kind: 'gotcha', title: 'Ticks', displayTitle: "KeyError: 'close'" });
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: topicPage([gotcha, summary('sizing')], 45) });

    renderAt('/topics/risk-management/?page=2');

    expect(await screen.findByRole('heading', { level: 1, name: 'Topic: Risk Management' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/topics/risk-management/posts', { params: { page: 1, size: 20 } });
    expect(document.title).toBe('Topic: Risk Management' + TITLE_SUFFIX);
    expect(screen.getByText('45 posts')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: "KeyError: 'close'" })).toHaveAttribute('href', '/posts/ticks/');
    expect(screen.queryByRole('link', { name: 'Ticks' })).toBeNull();
    expect(screen.getAllByRole('link', { name: 'Python' })[0]).toHaveAttribute('href', '/topics/python/');
    expect(screen.getByTitle('3')).toBeInTheDocument();
  });

  it('shows one post without a pager when everything fits on one page', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: topicPage([summary('one')], 1) });

    renderAt('/topics/risk-management/');

    expect(await screen.findByText('1 post')).toBeInTheDocument();
    expect(screen.queryByRole('list', { name: /pagination/i })).toBeNull();
    expect(screen.queryByTitle('1')).toBeNull();
  });

  it('shows the not-found page when the API answers 404', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', errorMessage('NOT_FOUND')));

    renderAt('/topics/secret/');

    expect(await screen.findByText('Page not found')).toBeInTheDocument();
  });

  it('shows the error message when the API fails', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', 'Something went wrong.'));

    renderAt('/topics/risk-management/');

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong.');
  });
});
