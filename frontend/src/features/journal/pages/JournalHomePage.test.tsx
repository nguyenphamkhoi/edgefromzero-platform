import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { JournalHomePage } from './JournalHomePage';

const SUMMARY = '/api/v1/journal/rule-alerts/summary';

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

/** Whether a mocked `get` asked for the trades to review. */
const toReview = (config: unknown) =>
  Boolean((config as { params?: { toReview?: boolean } } | undefined)?.params?.toReview);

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
    vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
      Promise.resolve({ data: url === SUMMARY ? [] : { items: [], page: 0, size: 1, total: 2 } }),
    );

    renderPage();

    expect(await screen.findByText('You journal 2 trading accounts.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Check your instruments' })).toHaveAttribute(
      'href',
      '/journal/instruments',
    );
    expect(screen.getByRole('link', { name: 'See your analytics' })).toHaveAttribute('href', '/journal/analytics');
    expect(screen.queryByRole('heading', { name: 'Rule alerts' })).toBeNull();
  });

  it('links the latest weekly review when it is still open', async () => {
    vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
      Promise.resolve({
        data:
          url === SUMMARY
            ? []
            : url === '/api/v1/journal/weekly-reviews'
              ? {
                  items: [
                    {
                      isoWeek: '2026-W50',
                      tradeCount: 3,
                      totalR: '2.0000',
                      completed: false,
                      createdAt: '2026-12-14T06:07:00Z',
                    },
                  ],
                  page: 0,
                  size: 1,
                  total: 1,
                }
              : { items: [], page: 0, size: 1, total: 2 },
      }),
    );

    renderPage();

    expect(await screen.findByRole('link', { name: 'Your weekly review for 2026-W50 is ready' })).toHaveAttribute(
      'href',
      '/journal/reviews/2026-W50',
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
      toReview: false,
      ruleFlags: [],
    };
    const get = vi.spyOn(apiClient, 'get').mockImplementation((url: string, config?: unknown) =>
      Promise.resolve(
        url === '/api/v1/journal/trades'
          ? {
              data: {
                items: toReview(config) ? [] : [trade],
                page: 0,
                size: 5,
                total: toReview(config) ? 0 : 1,
              },
            }
          : url === SUMMARY
            ? { data: [] }
            : { data: { items: [], page: 0, size: 1, total: 1, timeZone: 'UTC' } },
      ),
    );

    renderPage();

    expect(await screen.findByRole('link', { name: 'XAUUSD Short' })).toHaveAttribute('href', '/journal/trades/t1');
    expect(screen.getByText('-42 USD')).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/journal/trades', { params: { page: 0, size: 5 } });
  });

  it('shows the count of trades to review with the first five and a link to the list when some wait', async () => {
    const waiting = {
      id: 't2',
      accountId: 'a1',
      accountName: 'FTMO',
      instrumentId: 'i1',
      symbol: 'EURUSD',
      direction: 'LONG',
      status: 'CLOSED',
      openedAt: '2026-03-01T09:00:00Z',
      closedAt: '2026-03-01T10:00:00Z',
      createdAt: '2026-03-01T09:00:00Z',
      size: '1',
      netResult: '30',
      currency: 'USD',
      rMultiple: '0.6',
      setupId: null,
      setupName: null,
      tags: [],
      toReview: true,
      ruleFlags: [],
    };
    const get = vi
      .spyOn(apiClient, 'get')
      .mockImplementation((url: string, config?: unknown) =>
        Promise.resolve(
          url === '/api/v1/journal/trades'
            ? toReview(config)
              ? { data: { items: [waiting], page: 0, size: 5, total: 7 } }
              : { data: { items: [], page: 0, size: 5, total: 0 } }
            : url === SUMMARY
              ? { data: [] }
              : { data: { items: [], page: 0, size: 1, total: 1, timeZone: 'UTC' } },
        ),
      );

    renderPage();

    expect(await screen.findByRole('heading', { name: 'To review (7)' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'EURUSD Long' })).toHaveAttribute('href', '/journal/trades/t2?tab=review');
    expect(screen.getByRole('link', { name: 'All trades to review' })).toHaveAttribute(
      'href',
      '/journal/trades?toReview=true',
    );
    expect(get).toHaveBeenCalledWith('/api/v1/journal/trades', { params: { toReview: true, page: 0, size: 5 } });
  });
});
