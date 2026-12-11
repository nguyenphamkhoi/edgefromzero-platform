import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { Trade } from '../types';
import { TradePage } from './TradePage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const closed: Trade = {
  id: 't1',
  accountId: 'a1',
  accountName: 'FTMO 100k',
  currency: 'USD',
  instrumentId: 'i1',
  symbol: 'XAUUSD',
  setupId: 's1',
  setupName: 'London breakout',
  direction: 'LONG',
  status: 'CLOSED',
  timeframe: 'H1',
  planned: { entry: '2034', sl: '2030', tp: '2045', size: '1' },
  openedAt: '2026-03-02T09:00:00Z',
  closedAt: '2026-03-02T10:30:00Z',
  entryPrice: '2034.55',
  size: '1',
  initialSl: '2030',
  initialTp: '2045',
  finalSl: null,
  finalTp: null,
  commission: '-7',
  swap: '0',
  grossResult: '545',
  netResult: '538',
  initialRisk: '455',
  rMultiple: '1.1978',
  durationSeconds: 5400,
  planVsExecution: {
    entry: { planned: '2034', actual: '2034.55' },
    sl: { planned: '2030', actual: '2030' },
    tp: { planned: '2045', actual: '2045' },
    size: { planned: '1', actual: '1' },
  },
  exits: [{ exitedAt: '2026-03-02T10:30:00Z', price: '2040', size: '1', result: '545', resultEntered: false }],
  tags: ['breakout'],
  ruleFlags: [],
  source: 'MANUAL',
  createdAt: '2026-03-02T09:00:00Z',
  updatedAt: '2026-03-02T10:30:00Z',
  version: 3,
};

function renderPage(trade: Trade) {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
    Promise.resolve(url === '/api/v1/me' ? { data: { timeZone: 'UTC' } } : { data: trade }),
  );
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[`/journal/trades/${trade.id}`]}>
        <Routes>
          <Route path="/journal/trades/:id" element={<TradePage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: member }));

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('TradePage', () => {
  it('renders the figures and the plan-vs-execution table from the response', async () => {
    renderPage(closed);

    expect(await screen.findByRole('heading', { name: 'XAUUSD Long' })).toBeInTheDocument();
    expect(screen.getByText('Closed')).toBeInTheDocument();
    expect(screen.getByText('+538 USD')).toBeInTheDocument();
    expect(screen.getByText('+1.1978 R')).toBeInTheDocument();
    expect(screen.getByText('455 USD')).toBeInTheDocument();
    expect(screen.getByText('1 h 30 min')).toBeInTheDocument();
    const entryRow = screen.getByRole('row', { name: /^Entry/ });
    expect(within(entryRow).getByText('2034')).toBeInTheDocument();
    expect(within(entryRow).getByText('2034.55')).toBeInTheDocument();
    expect(screen.getByText('(computed)')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Edit exits' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Open' })).not.toBeInTheDocument();
    expect(document.title).toBe('XAUUSD long · EdgeFromZero');
  });

  it('shows a loss in red when the net result is negative', async () => {
    renderPage({ ...closed, netResult: '-120.5', rMultiple: '-0.2648' });

    expect(await screen.findByText('-120.5 USD')).toHaveClass('ant-typography-danger');
    expect(screen.getByText('-0.2648 R')).toHaveClass('ant-typography-danger');
  });

  it('refuses edited exits when they add up to more than the size', async () => {
    const user = userEvent.setup();
    const put = vi.spyOn(apiClient, 'put');
    renderPage(closed);

    await user.click(await screen.findByRole('button', { name: 'Edit exits' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Add partial exit' }));
    await user.type(within(dialog).getByLabelText('Exit 2 time'), '2026-03-02T11:00');
    await user.type(within(dialog).getByLabelText('Exit 2 price'), '2041');
    await user.type(within(dialog).getByLabelText('Exit 2 size'), '0.1');
    await user.click(within(dialog).getByRole('button', { name: 'Save exits' }));

    expect(
      await within(dialog).findByText("The exits add up to 1.1, more than the trade's size of 1."),
    ).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('opens a planned trade when the member confirms the opening', async () => {
    const user = userEvent.setup();
    const planned: Trade = { ...closed, status: 'PLANNED', openedAt: null, closedAt: null, exits: [] };
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...closed, status: 'OPEN', exits: [] } });
    renderPage(planned);

    await user.click(await screen.findByRole('button', { name: 'Open' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Opened at'), '2026-03-02T09:00');
    await user.click(within(dialog).getByRole('button', { name: 'Open' }));

    expect(post).toHaveBeenCalledWith('/api/v1/journal/trades/t1/open', {
      openedAt: '2026-03-02T09:00:00.000Z',
      entryPrice: '2034',
      size: '1',
      initialSl: '2030',
      initialTp: '2045',
      version: 3,
    });
  });

  it('links to the plan tab when the opening needs a complete plan', async () => {
    const user = userEvent.setup();
    const planned: Trade = { ...closed, status: 'PLANNED', openedAt: null, closedAt: null, exits: [] };
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'TRADE_PLAN_REQUIRED', errorMessage('TRADE_PLAN_REQUIRED')),
    );
    renderPage(planned);

    await user.click(await screen.findByRole('button', { name: 'Open' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Opened at'), '2026-03-02T09:00');
    await user.click(within(dialog).getByRole('button', { name: 'Open' }));

    expect(await within(dialog).findByText(errorMessage('TRADE_PLAN_REQUIRED'))).toBeInTheDocument();
    expect(within(dialog).getByRole('link', { name: 'Write the plan' })).toHaveAttribute(
      'href',
      '/journal/trades/t1?tab=plan',
    );
  });

  it('offers the review tab for a closed trade and has no mistakes tab', async () => {
    renderPage(closed);

    expect(await screen.findByRole('tab', { name: 'Review' })).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: 'Mistakes' })).not.toBeInTheDocument();
  });

  it('has no review tab when the trade is open', async () => {
    renderPage({ ...closed, status: 'OPEN', closedAt: null, exits: [] });

    expect(await screen.findByRole('tab', { name: 'Plan' })).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: 'Review' })).not.toBeInTheDocument();
  });
});
