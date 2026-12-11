import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import type { RuleAlert, RuleAlertSummary } from '../types';
import { RuleAlertsPanel } from './RuleAlertsPanel';

const LIST = '/api/v1/journal/rule-alerts';
const SUMMARY = '/api/v1/journal/rule-alerts/summary';

const summaries: RuleAlertSummary[] = [
  {
    rule: 'AFTER_LOSS',
    count: 3,
    closedCount: 2,
    wins: 0,
    losses: 2,
    totalR: '-2',
    netResult: '-120.5',
    currency: 'USD',
  },
  { rule: 'MAX_PER_DAY', count: 1, closedCount: 1, wins: 1, losses: 0, totalR: '1.5', netResult: null, currency: null },
];

const alert: RuleAlert = {
  id: 'r1',
  rule: 'AFTER_LOSS',
  limit: 30,
  createdAt: '2026-03-02T09:10:00Z',
  trade: {
    id: 't1',
    symbol: 'XAUUSD',
    direction: 'LONG',
    openedAt: '2026-03-02T09:10:00Z',
    status: 'CLOSED',
    netResult: '-60',
    currency: 'USD',
    rMultiple: '-1',
  },
};

function renderPanel(filter?: { accountId?: string }) {
  const get = vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    if (url === SUMMARY) return Promise.resolve({ data: summaries });
    if (url === LIST) return Promise.resolve({ data: { items: [alert], page: 0, size: 10, total: 1 } });
    return Promise.resolve({ data: { timeZone: 'UTC' } });
  });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <RuleAlertsPanel filter={filter} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return get;
}

afterEach(() => vi.restoreAllMocks());

describe('RuleAlertsPanel', () => {
  it('shows the outcomes per rule and each alert with its trade when there are alerts', async () => {
    renderPanel();

    const afterLoss = (await screen.findByText('After a loss', { selector: '.ant-card-head-title' })).closest(
      '.ant-card',
    ) as HTMLElement;
    expect(within(afterLoss).getByText('0 / 2')).toBeInTheDocument();
    expect(within(afterLoss).getByText('-2 R')).toBeInTheDocument();
    expect(within(afterLoss).getByText('-120.5 USD')).toBeInTheDocument();
    const daily = screen.getByText('Over the daily limit', { selector: '.ant-card-head-title' }).closest('.ant-card');
    expect(within(daily as HTMLElement).getByText('Mixed currencies')).toBeInTheDocument();
    expect(within(daily as HTMLElement).getByText('+1.5 R')).toBeInTheDocument();

    const row = await screen.findByRole('row', { name: /XAUUSD Long/ });
    expect(within(row).getByRole('link', { name: 'XAUUSD Long' })).toHaveAttribute('href', '/journal/trades/t1');
    expect(within(row).getByText('Within 30 min after a loss')).toBeInTheDocument();
    expect(within(row).getByText('Closed')).toBeInTheDocument();
    expect(within(row).getByText('-60 USD')).toBeInTheDocument();
    expect(within(row).getByText('-1 R')).toBeInTheDocument();
  });

  it('asks for one rule and sends the trade filter when a rule is chosen', async () => {
    const get = renderPanel({ accountId: 'a1' });
    const user = userEvent.setup();

    await screen.findByText('Within 30 min after a loss');
    const radio = screen.getByRole('radio', { name: 'Over the daily limit' });
    await user.click(radio.closest('label') as HTMLElement);

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith(LIST, {
        params: { accountId: 'a1', rule: 'MAX_PER_DAY', page: 0, size: 10 },
      }),
    );
    expect(get).toHaveBeenCalledWith(SUMMARY, { params: { accountId: 'a1' } });
  });
});
