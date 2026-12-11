import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { ChartReading, TradeImage } from '../../images/types';
import type { Trade } from '../types';
import { EditTradePage } from './EditTradePage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const open: Trade = {
  id: 't1',
  accountId: 'a1',
  accountName: 'Demo',
  currency: 'USD',
  instrumentId: 'i1',
  symbol: 'XAUUSD',
  setupId: null,
  setupName: null,
  direction: 'LONG',
  status: 'OPEN',
  timeframe: null,
  planned: { entry: null, sl: null, tp: null, size: null },
  openedAt: '2026-12-01T08:15:00Z',
  closedAt: null,
  entryPrice: '2034.55',
  size: '1',
  initialSl: null,
  initialTp: null,
  finalSl: null,
  finalTp: null,
  commission: '0',
  swap: '0',
  grossResult: null,
  netResult: null,
  initialRisk: null,
  rMultiple: null,
  durationSeconds: null,
  planVsExecution: {
    entry: { planned: null, actual: '2034.55' },
    sl: { planned: null, actual: null },
    tp: { planned: null, actual: null },
    size: { planned: null, actual: '1' },
  },
  exits: [],
  tags: [],
  ruleFlags: [],
  source: 'MANUAL',
  createdAt: '2026-12-01T08:15:00Z',
  updatedAt: '2026-12-01T08:15:00Z',
  version: 1,
};

const screenshot: TradeImage = {
  id: 'img1',
  tradeId: 't1',
  stage: 'AT_ENTRY',
  kind: 'FILE',
  contentPath: '/api/v1/journal/images/img1/content',
  externalUrl: null,
  width: 40,
  height: 30,
  bytes: 2048,
  caption: 'MT5 entry',
  createdAt: '2026-12-01T08:16:00Z',
};

const value = (text: string) => ({ value: text, confidence: 0.9, sourceText: text });

const reading: ChartReading = {
  fields: {
    symbol: value('XAUUSD'),
    timeframe: value('H1'),
    direction: value('SHORT'),
    entry: value('2041.35'),
    stopLoss: value('2025.00'),
    takeProfit: value('2060.00'),
    time: value('2026-12-01T09:00:00Z'),
  },
};

const page = { items: [], page: 0, size: 100, total: 0 };

function renderPage() {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    const answers: Record<string, unknown> = {
      '/api/v1/me': { timeZone: 'UTC' },
      '/api/v1/journal/trades/t1': open,
      '/api/v1/journal/trades/t1/images': [screenshot],
      '/api/v1/journal/storage': { usedBytes: 2048, quotaBytes: 500 * 1024 * 1024 },
      '/api/v1/journal/chart-reader': { available: true },
    };
    if (url.endsWith('/content')) return Promise.resolve({ data: new Blob(['png'], { type: 'image/png' }) });
    return Promise.resolve({ data: url in answers ? answers[url] : page });
  });
  const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: reading });
  const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: open });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/journal/trades/t1/edit']}>
        <Routes>
          <Route path="/journal/trades/:id/edit" element={<EditTradePage />} />
          <Route path="/journal/trades/:id" element={<p>Trade page</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return { post, put };
}

beforeEach(() => {
  useAuthStore.setState({ user: member });
  URL.createObjectURL = vi.fn(() => 'blob:screenshot');
  URL.revokeObjectURL = vi.fn();
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('EditTradePage', () => {
  it('fills only the empty fields from a screenshot and marks each when the member reads it', async () => {
    const user = userEvent.setup();
    const { post } = renderPage();

    await user.click(await screen.findByRole('button', { name: 'Read from image: MT5 entry' }, { timeout: 5000 }));

    expect(await screen.findByRole('status')).toHaveTextContent('3 empty fields filled from the image');
    expect(post).toHaveBeenCalledWith('/api/v1/journal/images/img1/reading');
    expect(screen.getByLabelText('Entry price')).toHaveValue('2034.55');
    expect(screen.getByLabelText('Opened at')).toHaveValue('2026-12-01T08:15');
    expect(screen.getByRole('radio', { name: 'Long' })).toBeChecked();
    expect(screen.getByLabelText('Initial stop loss (optional)')).toHaveValue('2025.00');
    expect(screen.getByLabelText('Initial take profit (optional)')).toHaveValue('2060.00');
    expect(screen.getAllByText('Read from image — confirm')).toHaveLength(3);
    expect(screen.getByRole('button', { name: 'Confirm Timeframe' })).toBeInTheDocument();
  });

  it('keeps Save disabled until every mark is confirmed when values were read', async () => {
    const user = userEvent.setup();
    const { put } = renderPage();
    await user.click(await screen.findByRole('button', { name: 'Read from image: MT5 entry' }, { timeout: 5000 }));
    await screen.findByRole('status');
    const save = screen.getByRole('button', { name: 'Save' });

    expect(save).toBeDisabled();
    expect(screen.getByText('Confirm the values read from the image to save.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Confirm Initial stop loss (optional)' }));
    await user.click(screen.getByRole('button', { name: 'Confirm Timeframe' }));
    expect(save).toBeDisabled();

    await user.clear(screen.getByLabelText('Initial take profit (optional)'));
    await user.type(screen.getByLabelText('Initial take profit (optional)'), '2058');

    expect(screen.queryByText('Read from image — confirm')).not.toBeInTheDocument();
    expect(save).toBeEnabled();
    await user.click(save);
    await waitFor(() => expect(put).toHaveBeenCalled());
    expect(put.mock.calls[0]?.[1]).toMatchObject({ timeframe: 'H1', initialSl: '2025.00', initialTp: '2058' });
  });
});
