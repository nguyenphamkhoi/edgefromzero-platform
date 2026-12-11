import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { TITLE_SUFFIX } from '../../../shared/hooks/usePageTitle';
import type { PublicSeries } from '../types';
import { SeriesPage } from './SeriesPage';

vi.mock('../components/SeriesProgress', () => ({
  LessonProgressSlot: ({ lesson }: { lesson: { slug: string } }) => (
    <span data-testid="slot-progress">{lesson.slug}</span>
  ),
  SeriesProgressSummarySlot: ({ series }: { series: { slug: string } }) => (
    <span data-testid="slot-summary">{series.slug}</span>
  ),
}));

const series: PublicSeries = {
  slug: 'risk-basics',
  title: 'Risk basics',
  description: 'How to size and stop.',
  status: 'ongoing',
  lessons: [
    {
      position: 1,
      slug: 'stops',
      title: 'Stops',
      displayTitle: 'Stops',
      kind: 'article',
      excerpt: 'Where the stop goes.',
      publishedAt: '2026-12-01T10:00:00Z',
      readingMinutes: 3,
    },
    {
      position: 2,
      slug: 'keyerror',
      title: 'Close column',
      displayTitle: "KeyError: 'close'",
      kind: 'gotcha',
      excerpt: 'A missing column.',
      publishedAt: '2026-12-02T10:00:00Z',
      readingMinutes: 1,
    },
  ],
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/series/risk-basics/']}>
        <Routes>
          <Route path="series/:slug" element={<SeriesPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('SeriesPage', () => {
  it('lists the lessons in order with their links, the status badge and the progress slots when it loads', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: series });

    renderPage();

    expect(await screen.findByRole('heading', { level: 1, name: 'Risk basics' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/series/risk-basics');
    expect(document.title).toBe('Risk basics' + TITLE_SUFFIX);
    expect(screen.getByText('Ongoing')).toBeInTheDocument();
    expect(screen.getByText('How to size and stop.')).toBeInTheDocument();
    const items = within(screen.getByRole('list')).getAllByRole('listitem');
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveTextContent('Lesson 1');
    expect(within(items[1]!).getByRole('link', { name: "KeyError: 'close'" })).toHaveAttribute(
      'href',
      '/posts/keyerror/',
    );
    expect(screen.getAllByTestId('slot-progress').map((slot) => slot.textContent)).toEqual(['stops', 'keyerror']);
    expect(screen.getByTestId('slot-summary')).toHaveTextContent('risk-basics');
  });

  it('says the first lesson is on its way when the series has no published lesson', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { ...series, status: 'completed', lessons: [] } });

    renderPage();

    expect(await screen.findByText('The first lesson is on its way.')).toBeInTheDocument();
    expect(screen.getByText('Completed')).toBeInTheDocument();
    expect(screen.queryByRole('list')).toBeNull();
  });

  it('shows the not-found page when the API answers 404', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', errorMessage('NOT_FOUND')));

    renderPage();

    expect(await screen.findByText('Page not found')).toBeInTheDocument();
  });
});
