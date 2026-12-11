import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { TITLE_SUFFIX } from '../../../shared/hooks/usePageTitle';
import type { GotchaEntry, GotchaPage } from '../types';
import { GotchasPage } from './GotchasPage';

const EXCERPT = 'An excerpt that is long enough to pass the fifty character rule.';

function entry(slug: string, errorText: string): GotchaEntry {
  return { slug, errorText, excerpt: EXCERPT, publishedAt: '2026-12-01T10:00:00Z' };
}

function gotchaPage(items: GotchaEntry[], total: number): GotchaPage {
  return { items, page: 0, size: 20, total };
}

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="gotchas" element={<GotchasPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('GotchasPage', () => {
  it('titles each entry with its error text as code linking to the post when gotchas exist', async () => {
    const markup = 'ValueError: <b>bad</b> & "quoted"';
    const get = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValue({ data: gotchaPage([entry('ticks', "KeyError: 'close'"), entry('markup', markup)], 45) });

    const { container } = renderAt('/gotchas/?page=3');

    const link = await screen.findByRole('link', { name: "KeyError: 'close'" });
    expect(link).toHaveAttribute('href', '/posts/ticks/');
    expect(link.querySelector('code')).toHaveTextContent("KeyError: 'close'");
    expect(get).toHaveBeenCalledWith('/api/v1/public/gotchas', { params: { page: 2, size: 20 } });
    expect(document.title).toBe('Gotchas' + TITLE_SUFFIX);
    expect(
      screen.getByText('Each error is quoted verbatim, so pasting it into search finds the fix.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: markup })).toHaveAttribute('href', '/posts/markup/');
    expect(container.querySelector('b')).toBeNull();
    expect(screen.getAllByText(EXCERPT)).toHaveLength(2);
    expect(screen.getByTitle('3')).toBeInTheDocument();
  });

  it('shows the empty state when no gotcha is published', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: gotchaPage([], 0) });

    renderAt('/gotchas/');

    expect(await screen.findByText('None logged yet.')).toBeInTheDocument();
  });
});
