import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import type { JournalStorage, TradeImage } from '../types';
import { TradeImagesPanel } from './TradeImagesPanel';

const fileImage: TradeImage = {
  id: 'img1',
  tradeId: 't1',
  stage: 'AT_ENTRY',
  kind: 'FILE',
  contentPath: '/api/v1/journal/images/img1/content',
  externalUrl: null,
  width: 40,
  height: 30,
  bytes: 2048,
  caption: 'Entry on the retest',
  createdAt: '2026-12-01T08:00:00Z',
};

const linkImage: TradeImage = {
  id: 'img2',
  tradeId: 't1',
  stage: 'BEFORE_ENTRY',
  kind: 'LINK',
  contentPath: null,
  externalUrl: 'https://www.tradingview.com/x/AbC123/',
  width: null,
  height: null,
  bytes: 0,
  caption: null,
  createdAt: '2026-12-01T07:00:00Z',
};

const storage: JournalStorage = { usedBytes: 3 * 1024 * 1024, quotaBytes: 500 * 1024 * 1024 };

function renderPanel(images: TradeImage[]) {
  const get = vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    if (url === '/api/v1/journal/storage') return Promise.resolve({ data: storage });
    if (url.endsWith('/content')) return Promise.resolve({ data: new Blob(['png'], { type: 'image/png' }) });
    return Promise.resolve({ data: images });
  });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const view = render(
    <QueryClientProvider client={queryClient}>
      <TradeImagesPanel tradeId="t1" />
    </QueryClientProvider>,
  );
  return { get, ...view };
}

function paste(target: HTMLElement, file: File) {
  fireEvent.paste(target, {
    clipboardData: { items: [{ kind: 'file', type: file.type, getAsFile: () => file }] },
  });
}

const png = () => new File(['png-bytes'], 'image.png', { type: 'image/png' });

beforeEach(() => {
  URL.createObjectURL = vi.fn(() => 'blob:screenshot');
  URL.revokeObjectURL = vi.fn();
});

afterEach(() => vi.restoreAllMocks());

describe('TradeImagesPanel', () => {
  it('groups the images by stage, loads a file as a blob and shows a link as a link when it renders', async () => {
    const { get, unmount } = renderPanel([fileImage, linkImage]);

    expect(await screen.findByRole('heading', { name: 'Before entry' })).toBeInTheDocument();
    const headings = screen.getAllByRole('heading').map((heading) => heading.textContent);
    expect(headings).toEqual(['Before entry', 'At entry']);
    const link = screen.getByRole('link', { name: 'TradingView snapshot' });
    expect(link).toHaveAttribute('href', 'https://www.tradingview.com/x/AbC123/');
    expect(link).toHaveAttribute('target', '_blank');
    expect(link).toHaveAttribute('rel', 'noopener noreferrer');
    const image = await screen.findByRole('img', { name: 'Entry on the retest' });
    expect(image).toHaveAttribute('src', 'blob:screenshot');
    expect(get).toHaveBeenCalledWith('/api/v1/journal/images/img1/content', { responseType: 'blob' });
    expect(await screen.findByText('Storage used: 3 MB of 500 MB')).toBeInTheDocument();

    unmount();
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:screenshot');
  });

  it('uploads a pasted image at the chosen stage when an image is pasted', async () => {
    const user = userEvent.setup();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: fileImage });
    renderPanel([]);

    paste(await screen.findByRole('region', { name: 'Screenshots' }), png());
    const dialog = await screen.findByRole('dialog', { name: 'Add screenshot' });
    expect(within(dialog).getByText('At entry')).toBeInTheDocument();
    await user.type(within(dialog).getByLabelText('Caption (optional)'), 'Pasted chart');
    await user.click(within(dialog).getByRole('button', { name: 'Upload' }));

    await waitFor(() => expect(post).toHaveBeenCalledTimes(1));
    const [url, body] = post.mock.calls[0] as [string, FormData];
    expect(url).toBe('/api/v1/journal/trades/t1/images');
    expect(body.get('stage')).toBe('AT_ENTRY');
    expect(body.get('caption')).toBe('Pasted chart');
    expect(body.get('file')).toBeInstanceOf(File);
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Add screenshot' })).not.toBeInTheDocument());
  });

  it('shows the quota error when the storage is full', async () => {
    const user = userEvent.setup();
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(409, 'QUOTA_EXCEEDED', errorMessage('QUOTA_EXCEEDED')));
    renderPanel([]);

    paste(await screen.findByRole('region', { name: 'Screenshots' }), png());
    const dialog = await screen.findByRole('dialog', { name: 'Add screenshot' });
    await user.click(within(dialog).getByRole('button', { name: 'Upload' }));

    expect(await within(dialog).findByText('You have used all your storage space.')).toBeInTheDocument();
  });

  it('shows the error and sends nothing when the link is not a TradingView snapshot link', async () => {
    const user = userEvent.setup();
    const post = vi.spyOn(apiClient, 'post');
    renderPanel([]);

    await user.click(await screen.findByRole('button', { name: 'Add TradingView link' }));
    const dialog = await screen.findByRole('dialog', { name: 'Add TradingView link' });
    await user.type(within(dialog).getByLabelText('Snapshot link'), 'https://www.tradingview.com/chart/AbC123/');
    await user.click(within(dialog).getByRole('button', { name: 'Add link' }));

    expect(
      await within(dialog).findByText(
        'Paste a TradingView snapshot link, such as https://www.tradingview.com/x/AbC123/.',
      ),
    ).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('adds a valid link when the link is a snapshot link', async () => {
    const user = userEvent.setup();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: linkImage });
    renderPanel([]);

    await user.click(await screen.findByRole('button', { name: 'Add TradingView link' }));
    const dialog = await screen.findByRole('dialog', { name: 'Add TradingView link' });
    await user.type(within(dialog).getByLabelText('Snapshot link'), 'https://www.tradingview.com/x/AbC123/');
    await user.click(within(dialog).getByRole('button', { name: 'Add link' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/journal/trades/t1/image-links', {
        url: 'https://www.tradingview.com/x/AbC123/',
        stage: 'AT_ENTRY',
        caption: null,
      }),
    );
  });

  it('deletes an image after the confirmation when Delete is pressed', async () => {
    const user = userEvent.setup();
    const remove = vi.spyOn(apiClient, 'delete').mockResolvedValue({ data: undefined });
    renderPanel([linkImage]);

    await user.click(await screen.findByRole('button', { name: 'Delete Before entry screenshot' }));
    const dialog = await screen.findByRole('dialog', { name: 'Delete screenshot' });
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));

    await waitFor(() => expect(remove).toHaveBeenCalledWith('/api/v1/journal/images/img2'));
  });

  it('ignores a paste without a PNG or JPEG when a WebP is pasted', async () => {
    renderPanel([]);

    paste(
      await screen.findByRole('region', { name: 'Screenshots' }),
      new File(['x'], 'a.webp', { type: 'image/webp' }),
    );

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});
