import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import type { PostImageView } from '../types';
import { CoverPicker } from './CoverPicker';

const image: PostImageView = {
  id: 'i1',
  key: 'public/content/2026/a.png',
  url: '/media/content/2026/a.png',
  width: 800,
  height: 450,
  bytes: 1234,
  alt: 'A price chart',
  createdAt: '2026-12-10T10:00:00Z',
};

function renderPicker(props: Partial<Parameters<typeof CoverPicker>[0]> = {}) {
  const onChange = vi.fn();
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <CoverPicker postId="p1" coverKey="" coverAlt="" onChange={onChange} {...props} />
    </QueryClientProvider>,
  );
  return onChange;
}

afterEach(() => vi.restoreAllMocks());

describe('CoverPicker', () => {
  it('shows the cover with its alt text and removes it when the member asks', async () => {
    const onChange = renderPicker({ coverKey: image.key, coverAlt: 'Chart' });

    expect(screen.getByRole('img', { name: 'Chart' })).toHaveAttribute('src', '/media/content/2026/a.png');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Remove the cover' }));

    expect(onChange).toHaveBeenCalledWith('', '');
  });

  it('picks a recent image with its alt text when one is chosen in the dialog', async () => {
    const list = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [image] });
    const user = userEvent.setup();
    const onChange = renderPicker();

    await user.click(screen.getByRole('button', { name: 'Choose a cover…' }));
    await user.click(await screen.findByRole('button', { name: 'Use A price chart' }));
    await user.click(screen.getByRole('button', { name: 'Use as cover' }));

    await waitFor(() => expect(onChange).toHaveBeenCalledWith(image.key, 'A price chart'));
    expect(list).toHaveBeenCalledWith('/api/v1/posts/images', { params: { postId: 'p1', size: 30 } });
  });

  it('asks for an image and its alt text when the dialog is confirmed empty', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });
    const user = userEvent.setup();
    const onChange = renderPicker();

    await user.click(screen.getByRole('button', { name: 'Choose a cover…' }));
    expect(await screen.findByText('No uploaded images yet.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Use as cover' }));

    expect(await screen.findByText('Choose or upload an image.')).toBeInTheDocument();
    expect(screen.getByText('Describe the cover image.')).toBeInTheDocument();
    expect(onChange).not.toHaveBeenCalled();
  });

  it('uploads a new image and selects it when a file is picked', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });
    const send = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValue({ data: { ...image, key: 'public/content/2026/b.png' } });
    const user = userEvent.setup();
    const onChange = renderPicker();

    await user.click(screen.getByRole('button', { name: 'Choose a cover…' }));
    await user.upload(screen.getByLabelText('Cover file'), new File(['png'], 'b.png', { type: 'image/png' }));
    await waitFor(() =>
      expect(send).toHaveBeenCalledWith('/api/v1/posts/images', expect.any(FormData), expect.anything()),
    );
    await user.click(screen.getByRole('button', { name: 'Use as cover' }));

    await waitFor(() => expect(onChange).toHaveBeenCalledWith('public/content/2026/b.png', 'A price chart'));
  });

  it('shows the mapped message when the upload is over the quota', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'QUOTA_EXCEEDED', 'You have used all your storage space.'),
    );
    const user = userEvent.setup();
    renderPicker();

    await user.click(screen.getByRole('button', { name: 'Choose a cover…' }));
    await user.upload(screen.getByLabelText('Cover file'), new File(['png'], 'b.png', { type: 'image/png' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('You have used all your storage space.');
  });
});
