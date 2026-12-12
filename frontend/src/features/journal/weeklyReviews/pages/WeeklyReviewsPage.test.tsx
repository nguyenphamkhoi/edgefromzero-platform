import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { WeeklyReviewsPage } from './WeeklyReviewsPage';

const page = {
  items: [
    { isoWeek: '2026-W50', tradeCount: 3, totalR: '2.0000', completed: false, createdAt: '2026-12-14T06:07:00Z' },
    { isoWeek: '2026-W49', tradeCount: 0, totalR: null, completed: true, createdAt: '2026-12-07T06:07:00Z' },
  ],
  page: 0,
  size: 20,
  total: 2,
};

function renderPage() {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
    Promise.resolve({ data: url.endsWith('/weekly-reviews') ? page : { timeZone: 'UTC' } }),
  );
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/journal/reviews']}>
        <Routes>
          <Route path="/journal/reviews" element={<WeeklyReviewsPage />} />
          <Route path="/journal/reviews/:isoWeek" element={<p>Opened review</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('WeeklyReviewsPage', () => {
  it('lists the reviews newest week first with their status when some exist', async () => {
    renderPage();

    expect(await screen.findByRole('link', { name: '2026-W50' }, { timeout: 5000 })).toHaveAttribute(
      'href',
      '/journal/reviews/2026-W50',
    );
    expect(screen.getByText('+2.0000 R')).toBeInTheDocument();
    expect(screen.getByText('Open')).toBeInTheDocument();
    expect(screen.getByText('Completed')).toBeInTheDocument();
    expect(document.title).toBe('Weekly reviews · EdgeFromZero');
  });

  it('creates the review of a past week and opens it when the week is valid', async () => {
    const user = userEvent.setup();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { isoWeek: '2026-W40' } });
    renderPage();

    const week = await screen.findByLabelText('Review a past week', { selector: 'input' }, { timeout: 5000 });
    fireEvent.change(week, { target: { value: 'W40' } });
    await user.click(screen.getByRole('button', { name: 'Create review' }));
    expect(await screen.findByText('Enter a week such as 2026-W50.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();

    fireEvent.change(week, { target: { value: '2026-W40' } });
    await user.click(screen.getByRole('button', { name: 'Create review' }));

    expect(post).toHaveBeenCalledWith('/api/v1/journal/weekly-reviews', { isoWeek: '2026-W40' });
    expect(await screen.findByText('Opened review')).toBeInTheDocument();
  });
});
