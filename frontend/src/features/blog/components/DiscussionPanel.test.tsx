import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import type { DiscussionThread, PostDiscussion, PublicPost } from '../types';
import { DiscussionPanel } from './DiscussionPanel';

const post = { id: '0193b5a0-0000-7000-8000-00000000c014', slug: 'ticks' } as PublicPost;

const thread: DiscussionThread = {
  number: 42,
  slug: 'ticks-and-bars',
  url: '/forum/t/42/ticks-and-bars',
  replyCount: 5,
  locked: false,
  latestReplies: [
    {
      number: 3,
      author: { handle: 'ada', displayName: 'Ada', avatarUrl: null },
      excerpt: 'Use <b>closes</b> only.',
      createdAt: new Date(Date.now() - 2 * 3600 * 1000).toISOString(),
    },
    { number: 4, author: null, excerpt: 'I left.', createdAt: new Date().toISOString() },
  ],
};

function renderPanel(answer: () => Promise<{ data: PostDiscussion }>) {
  const get = vi.spyOn(apiClient, 'get').mockImplementation(answer);
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const view = render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <DiscussionPanel post={post} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return { get, view };
}

afterEach(() => vi.restoreAllMocks());

describe('DiscussionPanel', () => {
  it('shows the latest replies as text and a link to the thread when the thread exists', async () => {
    const { get } = renderPanel(async () => ({ data: { thread } }));

    const link = await screen.findByRole('link', { name: 'Join the discussion (5 replies)' });
    expect(link).toHaveAttribute('href', '/forum/t/42/ticks-and-bars');
    expect(get).toHaveBeenCalledTimes(1);
    expect(get).toHaveBeenCalledWith('/api/v1/public/posts/ticks/discussion');
    const items = screen.getByRole('list', { name: 'Latest replies' }).querySelectorAll('li');
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveTextContent('Ada');
    expect(items[0]).toHaveTextContent('2 hours ago');
    expect(items[0]).toHaveTextContent('Use <b>closes</b> only.');
    expect(items[0]?.querySelector('b')).toBeNull();
    expect(items[1]).toHaveTextContent('Deleted member');
    expect(items[1]).toHaveTextContent('just now');
    expect(screen.queryByText('Discussion closed.')).not.toBeInTheDocument();
  });

  it('says the discussion is closed when the thread is locked', async () => {
    renderPanel(async () => ({ data: { thread: { ...thread, locked: true, replyCount: 1, latestReplies: [] } } }));

    expect(await screen.findByText('Discussion closed.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Read the discussion (1 reply)' })).toBeInTheDocument();
    expect(screen.queryByRole('list', { name: 'Latest replies' })).not.toBeInTheDocument();
  });

  it('says the discussion opens shortly when the thread is not created yet', async () => {
    renderPanel(async () => ({ data: { thread: null } }));

    expect(await screen.findByText('Discussion opens shortly.')).toBeInTheDocument();
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
  });

  it('keeps its section while loading and renders nothing when the request fails', async () => {
    let fail: (error: unknown) => void = () => undefined;
    const { view } = renderPanel(
      () =>
        new Promise((_resolve, reject) => {
          fail = reject;
        }),
    );

    expect(screen.getByText('Loading the discussion…')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 2, name: 'Discussion' })).toBeInTheDocument();
    fail(new ApiError(404, 'NOT_FOUND', 'Post not found.'));

    await vi.waitFor(() => expect(view.container).toBeEmptyDOMElement());
  });
});
