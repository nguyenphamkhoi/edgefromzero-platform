import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { PostView, PreviewLink } from '../types';
import { SharePreviewButton } from './SharePreviewButton';

const author = {
  id: 'u1',
  handle: 'ada',
  displayName: 'Ada',
  roles: ['AUTHOR'],
  perms: ['POST_WRITE', 'POST_SUBMIT'],
  mfa: true,
};

const post: PostView = {
  id: 'p1',
  slug: 'socket-resets',
  title: 'Socket resets',
  excerpt: 'How to test a breakout rule on ten years of gold prices without fooling yourself.',
  kind: 'article',
  errorText: null,
  bodyHtml: '<p>Body</p>',
  topics: [],
  status: 'DRAFT',
  coverKey: null,
  coverAlt: null,
  youtubeId: null,
  repoRef: null,
  author: null,
  slugFrozen: false,
  createdAt: '2026-12-10T10:00:00Z',
  updatedAt: '2026-12-11T10:00:00Z',
  version: 3,
};

const link: PreviewLink = {
  url: 'http://localhost:5183/preview#token=' + 'x'.repeat(43),
  revisionNumber: 2,
  expiresAt: '2026-12-19T10:00:00Z',
};

function renderWith(unsaved = false) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <SharePreviewButton post={post} unsaved={unsaved} />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  useAuthStore.setState({ user: author });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('SharePreviewButton', () => {
  it('offers nothing when the member lacks POST_WRITE', () => {
    useAuthStore.setState({ user: { ...author, perms: [] } });
    renderWith();

    expect(screen.queryByRole('button', { name: 'Share preview' })).toBeNull();
  });

  it('creates a link and shows it with its revision, expiry and the replacement note when confirmed', async () => {
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: link });
    const user = userEvent.setup();
    const writeText = vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue();
    renderWith();

    await user.click(screen.getByRole('button', { name: 'Share preview' }));
    expect(screen.getByText(/A new link replaces the earlier links/)).toBeInTheDocument();
    expect(screen.queryByText(/unsaved changes/)).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Create link' }));

    expect(await screen.findByLabelText('Preview link')).toHaveValue(link.url);
    expect(send).toHaveBeenCalledWith('/api/v1/posts/p1/preview-links');
    expect(screen.getByRole('status')).toHaveTextContent('Shows revision 2 until');
    await user.click(screen.getByRole('button', { name: 'Copy link' }));
    expect(writeText).toHaveBeenCalledWith(link.url);
    expect(await screen.findByRole('button', { name: 'Copied' })).toBeInTheDocument();
  });

  it('warns that the link shows the saved version when the form has unsaved changes', async () => {
    const user = userEvent.setup();
    renderWith(true);

    await user.click(screen.getByRole('button', { name: 'Share preview' }));

    expect(screen.getByText(/You have unsaved changes/)).toBeInTheDocument();
  });

  it('shows the error and keeps the dialog open when the post cannot be shared', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(404, 'NOT_FOUND', 'That item was not found.'));
    const user = userEvent.setup();
    renderWith();

    await user.click(screen.getByRole('button', { name: 'Share preview' }));
    await user.click(screen.getByRole('button', { name: 'Create link' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('That item was not found.');
    expect(screen.getByRole('button', { name: 'Create link' })).toBeInTheDocument();
  });

  it('says the copy failed when the clipboard refuses', async () => {
    vi.spyOn(apiClient, 'post').mockResolvedValue({ data: link });
    const user = userEvent.setup();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('denied'));
    renderWith();

    await user.click(screen.getByRole('button', { name: 'Share preview' }));
    await user.click(screen.getByRole('button', { name: 'Create link' }));
    await user.click(await screen.findByRole('button', { name: 'Copy link' }));

    expect(await screen.findByRole('button', { name: 'Copy failed' })).toBeInTheDocument();
  });
});
