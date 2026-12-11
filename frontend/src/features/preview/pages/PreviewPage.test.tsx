import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import type { PostPreview } from '../types';
import { PreviewPage } from './PreviewPage';

const TOKEN = 'A'.repeat(21) + '_' + 'b-'.repeat(10) + 'c';

const preview: PostPreview = {
  title: 'Socket resets',
  displayTitle: 'Socket resets',
  excerpt: 'How to test a breakout rule on ten years of gold prices without fooling yourself.',
  kind: 'article',
  errorText: null,
  bodyHtml: '<p>Draft body</p><h2>Setup</h2><p>More</p>',
  topics: [{ slug: 'risk', name: 'Risk' }],
  coverUrl: null,
  coverAlt: null,
  youtubeId: null,
  repoRef: null,
  repoUrl: null,
  author: { handle: 'ada', displayName: 'Ada', avatarUrl: null },
  revisionNumber: 3,
  revisionCreatedAt: '2026-12-12T10:00:00Z',
  expiresAt: '2026-12-19T10:00:00Z',
};

function renderPage(entry: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>
        <Routes>
          <Route path="/preview" element={<PreviewPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function robots(): string | null {
  return document.head.querySelector('meta[name="robots"]')?.getAttribute('content') ?? null;
}

afterEach(() => vi.restoreAllMocks());

describe('PreviewPage', () => {
  it('posts the token from the fragment and shows the revision under the banner when the link is valid', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: preview });
    renderPage(`/preview#token=${TOKEN}`);

    expect(await screen.findByRole('heading', { level: 1, name: 'Socket resets' })).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/public/preview', { token: TOKEN });
    expect(screen.getByText('Preview of revision 3, not published')).toBeInTheDocument();
    expect(screen.getByText('Draft body')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Risk' })).toHaveAttribute('href', '/topics/risk/');
    expect(screen.getByText('By Ada')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /subscribe/i })).toBeNull();
    expect(document.title).toContain('Preview: Socket resets');
  });

  it('sets the robots meta tag while mounted and removes it when it unmounts', async () => {
    vi.spyOn(apiClient, 'post').mockResolvedValue({ data: preview });
    const view = renderPage(`/preview#token=${TOKEN}`);

    expect(robots()).toBe('noindex, nofollow');
    view.unmount();
    expect(robots()).toBeNull();
  });

  it('shows the plain invalid-link page when the token is unknown, expired or replaced', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(404, 'PREVIEW_NOT_FOUND', 'x'));
    renderPage(`/preview#token=${TOKEN}`);

    expect(await screen.findByRole('heading', { name: 'This preview link is not valid' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to the blog' })).toHaveAttribute('href', '/');
  });

  it('posts nothing and shows the invalid-link page when the link has no token', () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/preview');

    expect(screen.getByRole('heading', { name: 'This preview link is not valid' })).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('shows the error message when the read fails for another reason', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', 'Something went wrong.'));
    renderPage(`/preview#token=${TOKEN}`);

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong.');
  });

  it('titles a gotcha with its error text and keeps the title below when the post is a gotcha', async () => {
    vi.spyOn(apiClient, 'post').mockResolvedValue({
      data: { ...preview, kind: 'gotcha', errorText: 'ValueError: x', displayTitle: 'ValueError: x' },
    });
    renderPage(`/preview#token=${TOKEN}`);

    expect(await screen.findByRole('heading', { level: 1, name: 'ValueError: x' })).toBeInTheDocument();
    expect(screen.getByText('Socket resets')).toBeInTheDocument();
  });
});
