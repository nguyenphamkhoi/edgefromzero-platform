import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import type { PostView, RevisionPage, RevisionView } from '../types';
import { PostRevisionsPanel } from './PostRevisionsPanel';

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

const page: RevisionPage = {
  items: [
    {
      number: 2,
      reason: 'EDIT_PUBLISHED',
      title: 'Socket resets, live',
      createdAt: '2026-12-11T09:00:00Z',
      createdBy: { id: 'u2', handle: 'root', displayName: 'Root', avatarUrl: null },
      hasReviewComment: false,
    },
    {
      number: 1,
      reason: 'SUBMIT',
      title: 'Socket resets',
      createdAt: '2026-12-10T09:00:00Z',
      createdBy: null,
      hasReviewComment: true,
    },
  ],
  page: 0,
  size: 10,
  total: 2,
};

const revision: RevisionView = {
  number: 1,
  reason: 'SUBMIT',
  title: 'Socket resets',
  excerpt: 'The first excerpt of the post, long enough for the fifty character rule.',
  bodyHtml: '<p>First body</p>',
  reviewComment: 'Shorten the intro.',
  createdAt: '2026-12-10T09:00:00Z',
  createdBy: null,
};

function mockReads() {
  return vi
    .spyOn(apiClient, 'get')
    .mockImplementation((url: string) => Promise.resolve({ data: url.endsWith('/revisions') ? page : revision }));
}

function renderWith(view: PostView, onRestored = vi.fn()) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <PostRevisionsPanel post={view} onRestored={onRestored} />
    </QueryClientProvider>,
  );
  return onRestored;
}

/** The restore's confirmation (both dialogs share one test id, so it is found by its text). */
async function confirmDialog(): Promise<HTMLElement> {
  const text = await screen.findByText(/replace the post/);
  return text.closest('[role="dialog"]') as HTMLElement;
}

afterEach(() => vi.restoreAllMocks());

describe('PostRevisionsPanel', () => {
  it('lists the revisions newest first with reason, who and when when the post has some', async () => {
    const get = mockReads();
    renderWith(post);

    expect(await screen.findByText('Socket resets, live')).toBeInTheDocument();
    expect(screen.getByText('Live edit')).toBeInTheDocument();
    expect(screen.getByText('Submitted')).toBeInTheDocument();
    expect(screen.getByText('Root')).toBeInTheDocument();
    expect(screen.getByText('EdgeFromZero')).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/posts/p1/revisions', { params: { page: 0, size: 10 } });
  });

  it('shows the body and review comment and restores after the confirmation when a revision is opened', async () => {
    mockReads();
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...post, version: 4 } });
    const user = userEvent.setup();
    const onRestored = renderWith(post);

    await user.click(await screen.findByRole('button', { name: 'View revision 1' }));
    const viewer = await screen.findByRole('dialog', { name: 'Revision 1' });
    expect(await within(viewer).findByText('First body')).toBeInTheDocument();
    expect(within(viewer).getByText('Shorten the intro.')).toBeInTheDocument();
    await user.click(within(viewer).getByRole('button', { name: 'Restore' }));
    const confirm = await confirmDialog();
    await user.click(within(confirm).getByRole('button', { name: 'Restore' }));

    await waitFor(() => expect(send).toHaveBeenCalledWith('/api/v1/posts/p1/revisions/1/restore', { version: 3 }));
    await waitFor(() => expect(onRestored).toHaveBeenCalled());
  });

  it('disables the restore when the post is in review', async () => {
    mockReads();
    const user = userEvent.setup();
    renderWith({ ...post, status: 'IN_REVIEW' });

    await user.click(await screen.findByRole('button', { name: 'View revision 1' }));
    const viewer = await screen.findByRole('dialog', { name: 'Revision 1' });
    await within(viewer).findByText('First body');

    expect(within(viewer).getByRole('button', { name: 'Restore' })).toBeDisabled();
  });

  it('shows the conflict when the post changed before the restore', async () => {
    mockReads();
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'POST_VERSION_CONFLICT', errorMessage('POST_VERSION_CONFLICT')),
    );
    const user = userEvent.setup();
    const onRestored = renderWith(post);

    await user.click(await screen.findByRole('button', { name: 'View revision 1' }));
    const viewer = await screen.findByRole('dialog', { name: 'Revision 1' });
    await within(viewer).findByText('First body');
    await user.click(within(viewer).getByRole('button', { name: 'Restore' }));
    const confirm = await confirmDialog();
    await user.click(within(confirm).getByRole('button', { name: 'Restore' }));

    expect(await within(confirm).findByText(errorMessage('POST_VERSION_CONFLICT'))).toBeInTheDocument();
    expect(onRestored).not.toHaveBeenCalled();
  });
});
