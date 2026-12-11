import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { JournalHomePage } from './JournalHomePage';

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <JournalHomePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('JournalHomePage', () => {
  it('offers to add the first account when the member has none', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { items: [], page: 0, size: 1, total: 0 } });

    renderPage();

    expect(await screen.findByRole('link', { name: 'Add your first account' })).toHaveAttribute(
      'href',
      '/journal/accounts',
    );
    expect(document.title).toBe('Journal · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/journal/accounts', { params: { archived: 'all', page: 0, size: 1 } });
  });

  it('counts the accounts and links the sections when the member has some', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { items: [], page: 0, size: 1, total: 2 } });

    renderPage();

    expect(await screen.findByText('You journal 2 trading accounts.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Check your instruments' })).toHaveAttribute(
      'href',
      '/journal/instruments',
    );
  });

  it('lists the five latest trades when the member has some', async () => {
    const trade = {
      id: 't1',
      accountId: 'a1',
      accountName: 'FTMO',
      instrumentId: 'i1',
      symbol: 'XAUUSD',
      direction: 'SHORT',
      status: 'CLOSED',
      openedAt: '2026-03-02T09:00:00Z',
      closedAt: '2026-03-02T10:00:00Z',
      createdAt: '2026-03-02T09:00:00Z',
      size: '1',
      netResult: '-42',
      currency: 'USD',
      rMultiple: '-0.5',
      setupId: null,
      setupName: null,
      tags: [],
    };
    const get = vi
      .spyOn(apiClient, 'get')
      .mockImplementation((url: string) =>
        Promise.resolve(
          url === '/api/v1/journal/trades'
            ? { data: { items: [trade], page: 0, size: 5, total: 1 } }
            : { data: { items: [], page: 0, size: 1, total: 1, timeZone: 'UTC' } },
        ),
      );

    renderPage();

    expect(await screen.findByRole('link', { name: 'XAUUSD Short' })).toHaveAttribute('href', '/journal/trades/t1');
    expect(screen.getByText('-42 USD')).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/journal/trades', { params: { page: 0, size: 5 } });
  });
});
