import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import { member, otherAuthor, reactions, reply, replyPage, thread } from '../testData';
import type { Reactions, ThreadView } from '../types';
import { ThreadPage } from './ThreadPage';

const PATH = '/forum/t/7/position-sizing-rules';

function renderAt(path = PATH) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/forum/t/:number/:slug?" element={<ThreadPage />} />
          <Route path="/login" element={<div>login page</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

/**
 * Answers the thread (by another member unless overridden) and one reply by the default author; a reaction POST answers
 * `answers` and the reads return the answer afterwards, as the server would.
 */
function mockApi(overrides: Partial<ThreadView> = {}, answer?: (url: string) => Promise<Reactions>) {
  let threadReactions = reactions({ heart: 2 });
  let replyReactions = reactions({ bulb: 1 });
  const get = vi
    .spyOn(apiClient, 'get')
    .mockImplementation(async (url: string) =>
      url.endsWith('/replies')
        ? { data: replyPage([reply(1, { reactions: replyReactions })]) }
        : { data: thread({ author: otherAuthor, replyCount: 1, reactions: threadReactions, ...overrides }) },
    );
  const post = vi.spyOn(apiClient, 'post').mockImplementation(async (url: string) => {
    if (!url.endsWith('/reactions') || !answer) return { data: undefined };
    const data = await answer(url);
    if (url.includes('/replies/')) replyReactions = data;
    else threadReactions = data;
    return { data };
  });
  return { get, post };
}

/** The reaction POSTs among the calls (the page also pings its view). */
function reactionPosts(post: ReturnType<typeof mockApi>['post']) {
  return post.mock.calls.filter(([url]) => url.endsWith('/reactions'));
}

function firstPostBar() {
  return within(screen.getAllByRole('group', { name: 'Reactions' })[0]!);
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('ReactionBar on the thread page', () => {
  it('toggles a Reaction on the first post at once and posts its kind when a member presses it', async () => {
    let release: () => void = () => undefined;
    const { post } = mockApi(
      {},
      () =>
        new Promise((resolve) => {
          release = () => resolve(reactions({ heart: 3 }, ['heart']));
        }),
    );
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderAt();
    await screen.findByRole('article', { name: 'Reply #1' });

    const heart = firstPostBar().getByRole('button', { name: 'Heart, 2 reactions' });
    expect(heart).toHaveAttribute('aria-pressed', 'false');
    await userEvent.click(heart);

    // Shown before the server answers (optimistic).
    expect(await firstPostBar().findByRole('button', { name: 'Heart, 3 reactions' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    expect(post).toHaveBeenCalledWith('/api/v1/forum/threads/7/reactions', { kind: 'heart' });
    release();
    await waitFor(() => expect(reactionPosts(post)).toHaveLength(1));
    expect(await firstPostBar().findByRole('button', { name: 'Heart, 3 reactions' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
  });

  it('rolls the count back and shows the message when the toggle is refused', async () => {
    mockApi({}, async () => {
      throw new ApiError(403, 'MEMBER_MUTED', 'You are muted for now, so you cannot write in the forum.');
    });
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderAt();
    await screen.findByRole('article', { name: 'Reply #1' });

    await userEvent.click(firstPostBar().getByRole('button', { name: 'Thumbs up, 0 reactions' }));

    expect(await screen.findByText('You are muted for now, so you cannot write in the forum.')).toBeInTheDocument();
    expect(firstPostBar().getByRole('button', { name: 'Thumbs up, 0 reactions' })).toHaveAttribute(
      'aria-pressed',
      'false',
    );
  });

  it("toggles a Reaction on a reply through the reply endpoint when the reply is someone else's", async () => {
    const { post } = mockApi({}, async () => reactions({ bulb: 2 }, ['bulb']));
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE'], 'u3') });
    renderAt();
    const replyBar = within(
      within(await screen.findByRole('article', { name: 'Reply #1' })).getByRole('group', { name: 'Reactions' }),
    );

    await userEvent.click(replyBar.getByRole('button', { name: 'Insightful, 1 reaction' }));

    expect(await replyBar.findByRole('button', { name: 'Insightful, 2 reactions' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    expect(post).toHaveBeenCalledWith('/api/v1/forum/threads/7/replies/1/reactions', { kind: 'bulb' });
  });

  it("disables the buttons with the reason when the post is the member's own", async () => {
    const { post } = mockApi({}, async () => reactions());
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderAt();
    const own = within(
      within(await screen.findByRole('article', { name: 'Reply #1' })).getByRole('group', { name: 'Reactions' }),
    );

    for (const button of own.getAllByRole('button')) expect(button).toBeDisabled();
    for (const button of firstPostBar().getAllByRole('button')) expect(button).toBeEnabled();
    expect(own.getByRole('button', { name: 'Funny, 0 reactions' })).toHaveAccessibleDescription(
      'You cannot react to your own post.',
    );
    await userEvent.hover(own.getByRole('button', { name: 'Funny, 0 reactions' }).parentElement!);
    expect(await screen.findByRole('tooltip')).toHaveTextContent('You cannot react to your own post.');
    expect(reactionPosts(post)).toHaveLength(0);
  });

  it('sends a guest to the login page when they press a Reaction', async () => {
    const { post } = mockApi({}, async () => reactions());
    renderAt();
    await screen.findByRole('article', { name: 'Reply #1' });

    await userEvent.click(firstPostBar().getByRole('button', { name: 'Heart, 2 reactions' }));

    expect(await screen.findByText('login page')).toBeInTheDocument();
    expect(reactionPosts(post)).toHaveLength(0);
  });
});
