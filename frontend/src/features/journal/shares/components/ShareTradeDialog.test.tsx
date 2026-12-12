import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import type { TradeImage } from '../../images/types';
import type { Trade } from '../../trades/types';
import { ShareTradeDialog } from './ShareTradeDialog';

const trade = { id: 't1', status: 'CLOSED', symbol: 'XAUUSD', direction: 'LONG', version: 3 } as Trade;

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
  caption: 'Entry',
  createdAt: '2026-12-01T08:00:00Z',
};

const link: TradeImage = {
  ...screenshot,
  id: 'img2',
  kind: 'LINK',
  contentPath: null,
  externalUrl: 'https://www.tradingview.com/x/AbCd/',
};

const plan = { thesis: 'Sweep, then break', confluences: ['Session open'], htfContext: null, invalidation: '  ' };
const review = { wentWell: null, lesson: 'Wait for the close' };
const preview = {
  title: 'XAUUSD long · +1.00R',
  bodyHtml: '<ul><li><strong>Instrument:</strong> XAUUSD</li></ul><h3>Thesis</h3><p>Sweep, then break</p>',
  images: [{ imageId: 'img1', stage: 'AT_ENTRY' }],
};
const shared = {
  id: 's1',
  tradeId: 't1',
  title: preview.title,
  status: 'SHARED',
  sharedAt: '2026-12-12T08:00:00Z',
  unsharedAt: null,
  thread: null,
};

function renderDialog() {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    if (url.endsWith('/plan')) return Promise.resolve({ data: plan });
    if (url.endsWith('/review')) return Promise.resolve({ data: review });
    if (url.endsWith('/images')) return Promise.resolve({ data: [screenshot, link] });
    if (url.endsWith('/content')) return Promise.resolve({ data: new Blob(['x'], { type: 'image/png' }) });
    if (url.endsWith('/shares')) {
      return Promise.resolve({
        data: { items: [{ ...shared, thread: { number: 42, slug: 'xauusd-long' } }], page: 0, size: 20, total: 1 },
      });
    }
    return Promise.reject(new Error(`Unexpected GET ${url}`));
  });
  const post = vi
    .spyOn(apiClient, 'post')
    .mockImplementation((url: string) => Promise.resolve({ data: url.endsWith('/share-preview') ? preview : shared }));
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ShareTradeDialog trade={trade} onClose={vi.fn()} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return post;
}

beforeEach(() => {
  URL.createObjectURL = vi.fn(() => 'blob:screenshot');
  URL.revokeObjectURL = vi.fn();
});

afterEach(() => vi.restoreAllMocks());

describe('ShareTradeDialog', () => {
  it('offers only texts with content and file screenshots, and sends only the ticked ones when previewing', async () => {
    const user = userEvent.setup();
    const post = renderDialog();

    const thesis = await screen.findByRole('checkbox', { name: 'Thesis' }, { timeout: 5000 });
    expect(screen.getByRole('checkbox', { name: 'Confluences' })).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Lesson' })).toBeInTheDocument();
    expect(screen.queryByRole('checkbox', { name: 'Invalidation' })).not.toBeInTheDocument();
    expect(screen.queryByRole('checkbox', { name: 'What went well' })).not.toBeInTheDocument();
    expect(screen.getAllByRole('checkbox', { name: /At entry/ })).toHaveLength(1);
    expect(screen.getByText(/Free text is posted exactly as you wrote it/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Post' })).toBeDisabled();

    await user.click(thesis);
    await user.click(screen.getByRole('checkbox', { name: 'At entry: Entry' }));
    await user.click(screen.getByRole('button', { name: 'Preview' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/journal/trades/t1/share-preview', {
        fields: ['THESIS'],
        imageIds: ['img1'],
      }),
    );
    const section = await screen.findByRole('region', { name: 'Preview' });
    expect(section).toHaveTextContent('XAUUSD long · +1.00R');
    expect(section).toHaveTextContent('Sweep, then break');
    expect(await screen.findByRole('img', { name: 'At entry' })).toHaveAttribute('src', 'blob:screenshot');
  });

  it('posts the previewed choice and links the thread once it exists when posted', async () => {
    const user = userEvent.setup();
    const post = renderDialog();

    await user.click(await screen.findByRole('checkbox', { name: 'Lesson' }, { timeout: 5000 }));
    await user.click(screen.getByRole('button', { name: 'Preview' }));
    await screen.findByRole('region', { name: 'Preview' });
    await user.click(screen.getByRole('button', { name: 'Post' }));

    expect(post).toHaveBeenLastCalledWith('/api/v1/journal/trades/t1/shares', { fields: ['LESSON'], imageIds: [] });
    expect(await screen.findByRole('link', { name: 'Open the thread' }, { timeout: 5000 })).toHaveAttribute(
      'href',
      '/forum/t/42/xauusd-long',
    );
  });
});
