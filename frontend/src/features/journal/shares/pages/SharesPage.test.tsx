import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { SharesPage } from './SharesPage';

const page = {
  items: [
    {
      id: 's2',
      tradeId: 't2',
      title: 'EURUSD short · +2.00R',
      status: 'SHARED',
      sharedAt: '2026-12-12T08:00:00Z',
      unsharedAt: null,
      thread: { number: 42, slug: 'eurusd-short' },
    },
    {
      id: 's1',
      tradeId: null,
      title: 'XAUUSD long trade review',
      status: 'UNSHARED',
      sharedAt: '2026-12-10T08:00:00Z',
      unsharedAt: '2026-12-11T08:00:00Z',
      thread: null,
    },
  ],
  page: 0,
  size: 20,
  total: 2,
};

function renderPage() {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
    Promise.resolve({ data: url.endsWith('/shares') ? page : { timeZone: 'UTC' } }),
  );
  const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...page.items[0], status: 'UNSHARED' } });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <SharesPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return post;
}

afterEach(() => vi.restoreAllMocks());

describe('SharesPage', () => {
  it('lists the shares with the thread link and unshares only after the confirmation when Unshare is pressed', async () => {
    const user = userEvent.setup();
    const post = renderPage();

    expect(await screen.findByRole('link', { name: 'Open the thread' }, { timeout: 5000 })).toHaveAttribute(
      'href',
      '/forum/t/42/eurusd-short',
    );
    expect(screen.getByText('XAUUSD long trade review')).toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: /Unshare/ })).toHaveLength(1);

    await user.click(screen.getByRole('button', { name: 'Unshare EURUSD short · +2.00R' }));
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent('Its forum thread is hidden');
    expect(post).not.toHaveBeenCalled();

    await user.click(within(dialog).getByRole('button', { name: 'Unshare' }));

    expect(post).toHaveBeenCalledWith('/api/v1/journal/shares/s2/unshare');
  });
});
