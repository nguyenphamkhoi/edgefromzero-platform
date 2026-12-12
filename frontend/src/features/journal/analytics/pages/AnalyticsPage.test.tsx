import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { linePath } from '../../../../shared/components/SvgChart';
import { toAnalyticsFilter } from '../filter';
import type { Analytics, BreakdownRow } from '../types';
import { AnalyticsPage } from './AnalyticsPage';

const ANALYTICS = '/api/v1/journal/analytics';

function empty(key: string, label: string): BreakdownRow {
  return {
    key,
    label,
    tradeCount: 0,
    wins: 0,
    losses: 0,
    winRate: null,
    expectancyR: null,
    totalR: null,
    netResult: null,
  };
}

const WEEKDAYS = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];

const RESPONSE: Analytics = {
  tradeCount: 12,
  wins: 6,
  losses: 5,
  breakevens: 1,
  winRate: '0.5455',
  avgWinR: '1.4500',
  avgLossR: '-0.7500',
  expectancyR: '0.3182',
  expectancyMoney: '41.6667',
  netResult: '500.0000',
  currency: 'USD',
  mixedCurrencies: false,
  profitFactor: '2.3333',
  maxDrawdownR: '2.5000',
  maxDrawdownMoney: '200.0000',
  longestWinStreak: 2,
  longestLossStreak: 2,
  tradesWithoutR: 1,
  bySetup: [
    {
      key: 's1',
      label: 'Breakout',
      tradeCount: 5,
      wins: 3,
      losses: 2,
      winRate: '0.6000',
      expectancyR: '0.6000',
      totalR: '3.0000',
      netResult: '300.0000',
    },
  ],
  byMistake: [{ mistakeId: 'm1', name: 'Moved stop', group: 'EXECUTION', count: 2, totalCostR: '1.5000' }],
  byInstrument: [],
  byWeekday: WEEKDAYS.map((day) => empty(day.toUpperCase(), day)),
  byHour: Array.from({ length: 24 }, (_, hour) => empty(String(hour), `${hour}:00`)),
  equityCurveR: [
    { tradeId: 't1', closedAt: '2026-11-02T02:00:00Z', cumulativeR: '1.0000' },
    { tradeId: 't2', closedAt: '2026-11-02T21:30:00Z', cumulativeR: '0.5000' },
    { tradeId: 't3', closedAt: '2026-11-03T03:00:00Z', cumulativeR: '2.5000' },
  ],
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AnalyticsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function mockGet(analytics: () => Promise<{ data: Analytics }>) {
  return vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    if (url === ANALYTICS) return analytics();
    if (url.endsWith('/summary')) return Promise.resolve({ data: [] });
    return Promise.resolve({ data: { items: [], page: 0, size: 10, total: 0, timeZone: 'UTC' } });
  });
}

afterEach(() => vi.restoreAllMocks());

describe('AnalyticsPage', () => {
  it('renders the tiles from the response when trades match', async () => {
    const get = mockGet(() => Promise.resolve({ data: RESPONSE }));

    renderPage();

    expect(await screen.findByText('54.55%')).toBeInTheDocument();
    expect(document.title).toBe('Analytics · EdgeFromZero');
    expect(screen.getByText('0.32 R')).toBeInTheDocument();
    expect(screen.getByText('41.67 USD')).toBeInTheDocument();
    expect(screen.getByText('2.33')).toBeInTheDocument();
    expect(screen.getByText('200.00 USD')).toBeInTheDocument();
    expect(screen.getByText('1 without R left out')).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: 'Breakout' })).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: 'Moved stop' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Rule alerts' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith(ANALYTICS, { params: {} });
  });

  it('draws the equity curve through the points when trades have R', async () => {
    mockGet(() => Promise.resolve({ data: RESPONSE }));

    renderPage();

    const chart = await screen.findByRole('img', { name: /Equity curve/ });
    // The LineChart's plot box at its default 640 × 240 size.
    const expected = linePath([1, 0.5, 2.5], { left: 56, top: 16, width: 568, height: 188 });
    expect(within(chart.parentElement as HTMLElement).getByTestId('line-path')).toHaveAttribute('d', expected);
    expect(expected).toBe('M56,128.8 L340,166.4 L624,16');
  });

  it('shows a dash for undefined figures and names mixed currencies when the server sends no money', async () => {
    mockGet(() =>
      Promise.resolve({
        data: {
          ...RESPONSE,
          profitFactor: null,
          avgLossR: null,
          netResult: null,
          expectancyMoney: null,
          maxDrawdownMoney: null,
          currency: null,
          mixedCurrencies: true,
        },
      }),
    );

    renderPage();

    expect(await screen.findAllByText('Mixed currencies')).not.toHaveLength(0);
    const profitFactor = screen.getByText('Profit factor').closest('.ant-statistic') as HTMLElement;
    expect(within(profitFactor).getByText('—')).toBeInTheDocument();
  });

  it('says so when no closed trade matches the filter', async () => {
    mockGet(() =>
      Promise.resolve({ data: { ...RESPONSE, tradeCount: 0, equityCurveR: [], bySetup: [], byMistake: [] } }),
    );

    renderPage();

    expect(await screen.findByText('No closed trades match the filter.')).toBeInTheDocument();
  });

  it('shows the message when the filter matches too many trades', async () => {
    mockGet(() =>
      Promise.reject(new ApiError(400, 'ANALYTICS_TOO_MANY_TRADES', errorMessage('ANALYTICS_TOO_MANY_TRADES'))),
    );

    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent('more than 20,000 closed trades');
  });
});

describe('toAnalyticsFilter', () => {
  it('sends several accounts as one repeated parameter when more than one is chosen', () => {
    const filter = toAnalyticsFilter({ accountIds: ['a1', 'a2'], tag: 'london', fromDate: '2026-11-02' }, 'UTC');

    expect(filter).toEqual({ accountId: ['a1', 'a2'], tag: 'london', from: '2026-11-02T00:00:00.000Z' });
    expect(apiClient.getUri({ url: ANALYTICS, params: { accountId: filter.accountId } })).toBe(
      `${ANALYTICS}?accountId=a1&accountId=a2`,
    );
  });
});
