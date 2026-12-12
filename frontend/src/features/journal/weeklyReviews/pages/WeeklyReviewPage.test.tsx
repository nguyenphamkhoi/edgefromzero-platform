import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import type { WeeklyReview } from '../types';
import { WeeklyReviewPage } from './WeeklyReviewPage';

const review: WeeklyReview = {
  isoWeek: '2026-W50',
  from: '2026-12-07T00:00:00Z',
  to: '2026-12-14T00:00:00Z',
  figures: {
    tradeCount: 3,
    wins: 2,
    losses: 1,
    breakevens: 0,
    winRate: '0.6667',
    avgWinR: '1.5000',
    avgLossR: '-1.0000',
    expectancyR: '0.6667',
    expectancyMoney: '66.6667',
    netResult: '200.0000',
    currency: 'USD',
    mixedCurrencies: false,
    profitFactor: '3.0000',
    maxDrawdownR: '1.0000',
    maxDrawdownMoney: '100.0000',
    longestWinStreak: 2,
    longestLossStreak: 1,
    tradesWithoutR: 0,
    totalR: '2.0000',
  },
  topMistakes: [{ mistakeId: 'm1', name: 'Late entry', count: 2, totalCostR: '0.5000' }],
  bestTrade: { tradeId: 't1', gone: false, symbol: 'XAUUSD', direction: 'LONG', rMultiple: '2.0000', netResult: '200' },
  worstTrade: { tradeId: 't2', gone: true, symbol: null, direction: null, rMultiple: null, netResult: null },
  notes: 'Calm week',
  focusNextWeek: null,
  completedAt: null,
  version: 4,
};

function renderPage(data: WeeklyReview) {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
    Promise.resolve({ data: url.endsWith('/2026-W50') ? data : { timeZone: 'UTC' } }),
  );
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/journal/reviews/2026-W50']}>
        <Routes>
          <Route path="/journal/reviews/:isoWeek" element={<WeeklyReviewPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('WeeklyReviewPage', () => {
  it('renders the snapshot with tiles, mistakes and trade links when the review is loaded', async () => {
    renderPage(review);

    expect(await screen.findByRole('link', { name: 'XAUUSD Long' }, { timeout: 5000 })).toHaveAttribute(
      'href',
      '/journal/trades/t1',
    );
    expect(document.title).toBe('Weekly review 2026-W50 · EdgeFromZero');
    const figures = screen.getByRole('region', { name: 'Figures' });
    expect(within(figures).getByText('66.67%')).toBeInTheDocument();
    expect(within(figures).getByText('200.00 USD')).toBeInTheDocument();
    expect(screen.getByText('This trade was deleted.')).toBeInTheDocument();
    expect(screen.getByText('Late entry')).toBeInTheDocument();
    expect(screen.getByText('Cost 0.50 R')).toBeInTheDocument();
    expect(screen.getByLabelText('Notes')).toHaveValue('Calm week');
    expect(screen.getByRole('button', { name: 'Recompute' })).toBeInTheDocument();
  });

  it('sends the notes with completed and the loaded version when Complete is pressed', async () => {
    const user = userEvent.setup();
    const put = vi
      .spyOn(apiClient, 'put')
      .mockResolvedValue({ data: { ...review, completedAt: '2026-12-14T09:00:00Z' } });
    renderPage(review);

    const focus = await screen.findByLabelText('Focus for next week', undefined, { timeout: 5000 });
    await user.type(focus, 'Wait for the close');
    await user.click(screen.getByRole('button', { name: 'Complete' }));

    expect(put).toHaveBeenCalledWith('/api/v1/journal/weekly-reviews/2026-W50', {
      notes: 'Calm week',
      focusNextWeek: 'Wait for the close',
      completed: true,
      version: 4,
    });
  });

  it('hides Recompute and offers Reopen when the review is completed', async () => {
    renderPage({ ...review, completedAt: '2026-12-14T09:00:00Z' });

    expect(await screen.findByRole('button', { name: 'Reopen' }, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Recompute' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Complete' })).toBeNull();
    expect(screen.getByText('Completed')).toBeInTheDocument();
  });

  it('posts the loaded version when Recompute is pressed', async () => {
    const user = userEvent.setup();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...review, version: 5 } });
    renderPage(review);

    await user.click(await screen.findByRole('button', { name: 'Recompute' }, { timeout: 5000 }));

    expect(post).toHaveBeenCalledWith('/api/v1/journal/weekly-reviews/2026-W50/recompute', { version: 4 });
  });
});
