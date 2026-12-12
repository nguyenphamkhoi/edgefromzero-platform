import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import type { TradeImage } from '../../images/types';
import type { Trade } from '../types';
import { OpenTradeDialog } from './OpenTradeDialog';

const planned = {
  id: 't1',
  status: 'PLANNED',
  version: 2,
  planned: { entry: '2034.00', sl: '2030.00', tp: null, size: '1' },
} as Trade;

const screenshot: TradeImage = {
  id: 'img1',
  tradeId: 't1',
  stage: 'BEFORE_ENTRY',
  kind: 'FILE',
  contentPath: '/api/v1/journal/images/img1/content',
  externalUrl: null,
  width: 40,
  height: 30,
  bytes: 2048,
  caption: null,
  createdAt: '2026-12-01T08:00:00Z',
};

const value = (text: string) => ({ value: text, confidence: 0.8, sourceText: text });

function renderDialog() {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
    Promise.resolve({ data: url === '/api/v1/journal/chart-reader' ? { available: true } : [screenshot] }),
  );
  const post = vi.spyOn(apiClient, 'post').mockImplementation((url: string) =>
    Promise.resolve({
      data: url.endsWith('/reading')
        ? {
            fields: {
              entry: value('2041.35'),
              stopLoss: value('2035.00'),
              takeProfit: value('2055.00'),
              time: value('2026-12-01T08:15:00Z'),
            },
          }
        : planned,
    }),
  );
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <OpenTradeDialog trade={planned} timeZone="UTC" onClose={vi.fn()} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return post;
}

afterEach(() => vi.restoreAllMocks());

describe('OpenTradeDialog', () => {
  it('fills only the empty fields and blocks Open until each is confirmed when a screenshot is read', async () => {
    const user = userEvent.setup();
    const post = renderDialog();

    await user.click(
      await screen.findByRole('button', { name: 'Read from image: Before entry screenshot' }, { timeout: 5000 }),
    );

    expect(await screen.findByRole('status')).toHaveTextContent('2 empty fields filled from the image');
    expect(screen.getByLabelText('Opened at')).toHaveValue('2026-12-01T08:15');
    expect(screen.getByLabelText('Entry price')).toHaveValue('2034.00');
    expect(screen.getByLabelText('Initial stop loss (optional)')).toHaveValue('2030.00');
    expect(screen.getByLabelText('Initial take profit (optional)')).toHaveValue('2055.00');
    const openButton = screen.getByRole('button', { name: 'Open' });
    expect(openButton).toBeDisabled();

    await user.click(screen.getByRole('button', { name: 'Confirm Opened at' }));
    expect(openButton).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Confirm Initial take profit (optional)' }));

    expect(openButton).toBeEnabled();
    await user.click(openButton);
    expect(post).toHaveBeenLastCalledWith(
      '/api/v1/journal/trades/t1/open',
      expect.objectContaining({ openedAt: '2026-12-01T08:15:00.000Z', entryPrice: '2034.00', initialTp: '2055.00' }),
    );
  });
});
