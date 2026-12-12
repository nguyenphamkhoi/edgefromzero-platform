import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { READER_UNAVAILABLE } from '../reading';
import { useReadingTargetStore } from '../readingTarget';
import type { TradeImage } from '../types';
import { TradeImagesPanel } from './TradeImagesPanel';

const file: TradeImage = {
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
  ...file,
  id: 'img2',
  kind: 'LINK',
  contentPath: null,
  externalUrl: 'https://www.tradingview.com/x/AbC123/',
  width: null,
  height: null,
  bytes: 0,
  caption: 'Idea',
};

function renderPanel(available: boolean) {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    if (url === '/api/v1/journal/chart-reader') return Promise.resolve({ data: { available } });
    if (url === '/api/v1/journal/storage') return Promise.resolve({ data: { usedBytes: 0, quotaBytes: 1 } });
    if (url.endsWith('/content')) return Promise.resolve({ data: new Blob(['png'], { type: 'image/png' }) });
    return Promise.resolve({ data: [file, link] });
  });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <TradeImagesPanel tradeId="t1" />
    </QueryClientProvider>,
  );
}

function openForm(apply = vi.fn(() => 2)) {
  useReadingTargetStore.getState().register({ tradeId: 't1', key: Symbol('form'), apply });
  return apply;
}

beforeEach(() => {
  URL.createObjectURL = vi.fn(() => 'blob:screenshot');
  URL.revokeObjectURL = vi.fn();
});

afterEach(() => {
  vi.restoreAllMocks();
  useReadingTargetStore.setState({ target: null });
});

describe('ReadFromImageButton', () => {
  it('is not offered when no form of the trade is open', async () => {
    renderPanel(true);

    expect(await screen.findByRole('heading', { name: 'At entry' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Read from image/ })).not.toBeInTheDocument();
  });

  it('reads a file and hands the fields to the open form when it is pressed', async () => {
    const user = userEvent.setup();
    const apply = openForm();
    const fields = { entry: { value: '2041.35', confidence: 0.9, sourceText: '2041.35' } };
    vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { fields } });
    renderPanel(true);

    const buttons = await screen.findAllByRole('button', { name: /Read from image/ });
    expect(buttons).toHaveLength(1);
    await user.click(buttons[0] as HTMLElement);

    expect(await screen.findByRole('status')).toHaveTextContent('2 empty fields filled from the image');
    expect(apply).toHaveBeenCalledWith(fields);
  });

  it('is disabled and says why when the server has no chart reader', async () => {
    openForm();
    renderPanel(false);

    expect(await screen.findByText(READER_UNAVAILABLE)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Read from image: Entry' })).toBeDisabled();
  });

  it('shows the reason when the reader is busy', async () => {
    const user = userEvent.setup();
    const apply = openForm();
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(429, 'CHART_READER_BUSY', 'busy', [], 5));
    renderPanel(true);

    await user.click(await screen.findByRole('button', { name: 'Read from image: Entry' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(errorMessage('CHART_READER_BUSY'));
    expect(apply).not.toHaveBeenCalled();
  });
});
