import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { TITLE_SUFFIX } from '../../../shared/hooks/usePageTitle';
import type { PublicPost } from '../types';
import { useViewPing } from '../useViewPing';
import { PostPage } from './PostPage';

vi.mock('../components/SeriesNav', () => ({
  SeriesNav: ({ post }: { post: PublicPost }) => <div data-testid="slot-series">{post.slug}</div>,
}));
vi.mock('../components/DiscussionPanel', () => ({
  DiscussionPanel: ({ post }: { post: PublicPost }) => <div data-testid="slot-discussion">{post.slug}</div>,
}));
vi.mock('../useViewPing', () => ({ useViewPing: vi.fn() }));
vi.mock('../components/ReadMarker', () => ({
  ReadMarker: ({ post }: { post: PublicPost }) => <div data-testid="slot-read-marker">{post.id}</div>,
}));

const post: PublicPost = {
  id: '0193b5a0-0000-7000-8000-00000000c014',
  slug: 'ticks',
  title: 'Ticks and bars',
  displayTitle: "KeyError: 'close'",
  kind: 'gotcha',
  excerpt: 'An excerpt that is long enough to pass the fifty character rule.',
  coverUrl: null,
  coverAlt: null,
  topics: [{ slug: 'python', name: 'Python' }],
  publishedAt: '2026-12-01T10:00:00Z',
  readingMinutes: 4,
  errorText: "KeyError: 'close'",
  bodyHtml: '<h2>Cause [t=1:05]</h2><p>Text</p><h3>Fix</h3><p>More</p>',
  youtubeId: 'dQw4w9WgXcQ',
  repoRef: 'v1.0/risk',
  repoUrl: 'https://github.com/owner/trading/tree/v1.0%2Frisk',
  updatedAt: '2026-12-05T10:00:00Z',
  author: { handle: 'ada', displayName: 'Ada', avatarUrl: null },
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/posts/ticks/']}>
        <Routes>
          <Route path="posts/:slug" element={<PostPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('PostPage', () => {
  it('shows the post with its dates, reading time, contents, repo tag and newsletter form when it loads', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: post });

    const { container } = renderPage();

    expect(await screen.findByRole('heading', { level: 1, name: "KeyError: 'close'" })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/posts/ticks');
    expect(document.title).toBe("KeyError: 'close'" + TITLE_SUFFIX);
    const times = container.querySelectorAll('time');
    expect(Array.from(times).map((t) => t.getAttribute('datetime'))).toEqual([post.publishedAt, post.updatedAt]);
    expect(screen.getByText(/Updated/)).toBeInTheDocument();
    expect(screen.getByText(/4 min read/)).toBeInTheDocument();
    const toc = screen.getByRole('navigation', { name: 'Table of contents' });
    expect(toc.querySelectorAll('a')).toHaveLength(2);
    expect(toc).toHaveTextContent('Cause');
    expect(toc).not.toHaveTextContent('[t=');
    expect(screen.getByRole('link', { name: 'v1.0/risk' })).toHaveAttribute('href', post.repoUrl);
    expect(screen.getByRole('button', { name: 'Subscribe' })).toBeInTheDocument();
  });

  it('fills the series, discussion, read-marker and view-ping slots with the post when it loads', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: post });

    renderPage();

    expect(await screen.findByTestId('slot-series')).toHaveTextContent('ticks');
    expect(screen.getByTestId('slot-discussion')).toHaveTextContent('ticks');
    expect(screen.getByTestId('slot-read-marker')).toHaveTextContent(post.id);
    expect(vi.mocked(useViewPing)).toHaveBeenLastCalledWith('ticks');
  });

  it('shows no updated date and no contents when the post was not edited and has one heading', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: { ...post, updatedAt: null, bodyHtml: '<h2>Only</h2>', repoRef: null, repoUrl: null },
    });

    renderPage();

    expect(await screen.findByRole('heading', { level: 2, name: 'Only' })).toBeInTheDocument();
    expect(screen.queryByText(/Updated/)).toBeNull();
    expect(screen.queryByRole('navigation', { name: 'Table of contents' })).toBeNull();
    expect(screen.queryByText(/Code for this post/)).toBeNull();
  });

  it('links every topic to its topic page when the post loads', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: { ...post, topics: [...post.topics, { slug: 'risk-management', name: 'Risk Management' }] },
    });

    renderPage();

    expect(await screen.findByRole('link', { name: 'Python' })).toHaveAttribute('href', '/topics/python/');
    expect(screen.getByRole('link', { name: 'Risk Management' })).toHaveAttribute('href', '/topics/risk-management/');
  });

  it('shows the not-found page when the API answers 404', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', errorMessage('NOT_FOUND')));

    renderPage();

    expect(await screen.findByText('Page not found')).toBeInTheDocument();
  });
});
