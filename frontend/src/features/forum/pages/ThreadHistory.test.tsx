import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import { member, otherAuthor, reply, replyPage, thread } from '../testData';
import type { ForumRevisionPage, ReplyView, ThreadView } from '../types';
import { ThreadPage } from './ThreadPage';

const EDITED = '2026-12-11T11:00:00Z';
const moderator = { id: 'm1', handle: 'mod', displayName: 'Mo', avatarUrl: null, trustLevel: 3 };

const firstPostHistory: ForumRevisionPage = {
  items: [
    {
      revision: 2,
      title: 'Position sizing',
      bodyHtml: '<p>Second version</p>',
      editedBy: moderator,
      editedAt: EDITED,
    },
    {
      revision: 1,
      title: 'Sizing',
      bodyHtml: '<p>First version</p>',
      editedBy: null,
      editedAt: '2026-12-11T10:30:00Z',
    },
  ],
  page: 0,
  size: 20,
  total: 2,
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/forum/t/7/position-sizing-rules']}>
        <Routes>
          <Route path="/forum/t/:number/:slug?" element={<ThreadPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function mockApi(
  threadOverrides: Partial<ThreadView>,
  replies: ReplyView[] = [],
  history: ForumRevisionPage | ApiError = firstPostHistory,
) {
  vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
  return vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
    if (url.endsWith('/revisions')) {
      if (history instanceof ApiError) throw history;
      return { data: history };
    }
    if (url.endsWith('/replies')) return { data: replyPage(replies) };
    return { data: thread({ replyCount: replies.length, ...threadOverrides }) };
  });
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('ThreadPage edit history', () => {
  it('shows the edited marker without a history link to guests after a late edit', async () => {
    mockApi({ editedAt: EDITED });

    renderPage();

    expect(await screen.findByText(/edited/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /edited/ })).not.toBeInTheDocument();
  });

  it('shows no marker when the post was only edited within the first five minutes', async () => {
    mockApi({ editedAt: null }, [reply(1)]);

    renderPage();

    expect(await screen.findByRole('article', { name: 'Reply #1' })).toBeInTheDocument();
    expect(screen.queryByText(/edited/)).not.toBeInTheDocument();
  });

  it('offers no history link to another member', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE'], 'u3') });
    mockApi({ editedAt: EDITED }, [reply(1, { editedAt: EDITED })]);

    renderPage();

    const replyItem = await screen.findByRole('article', { name: 'Reply #1' });
    expect(within(replyItem).getByText(/edited/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /edited/ })).not.toBeInTheDocument();
  });

  it('lists the earlier versions of the first post to its author and gives the focus back on close', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const get = mockApi({ editedAt: EDITED });
    const user = userEvent.setup();

    renderPage();
    const marker = await screen.findByRole('button', { name: /edited/ });
    await user.click(marker);

    const dialog = await screen.findByRole('dialog', { name: 'Edit history of the first post' });
    const versions = await within(dialog).findAllByRole('article');
    expect(versions.map((v) => v.getAttribute('aria-label'))).toEqual(['Version 2', 'Version 1']);
    const [newest, oldest] = versions as [HTMLElement, HTMLElement];
    expect(within(newest).getByRole('heading', { name: 'Position sizing' })).toBeInTheDocument();
    expect(within(newest).getByText('Second version')).toBeInTheDocument();
    expect(within(newest).getByRole('link', { name: 'Mo' })).toHaveAttribute('href', '/members/mod');
    expect(within(oldest).getByText(/Deleted member/)).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/forum/threads/7/revisions', { params: { page: 0, size: 20 } });

    // The footer's Close (the header's × is named Close too).
    await user.click(within(dialog).getAllByRole('button', { name: 'Close' }).at(-1)!);

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.getByRole('button', { name: /edited/ })).toHaveFocus();
  });

  it('lets a moderator read the history of another member’s reply', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE', 'FORUM_MODERATE'], 'm1') });
    const get = mockApi({ author: otherAuthor }, [reply(3, { author: otherAuthor, editedAt: EDITED })], {
      items: [{ revision: 1, title: null, bodyHtml: '<p>Before the fix</p>', editedBy: otherAuthor, editedAt: EDITED }],
      page: 0,
      size: 20,
      total: 1,
    });
    const user = userEvent.setup();

    renderPage();
    const replyItem = await screen.findByRole('article', { name: 'Reply #3' });
    await user.click(within(replyItem).getByRole('button', { name: /edited/ }));

    const dialog = await screen.findByRole('dialog', { name: 'Edit history of reply #3' });
    expect(await within(dialog).findByText('Before the fix')).toBeInTheDocument();
    expect(within(dialog).queryByRole('heading', { level: 4 })).not.toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/forum/threads/7/replies/3/revisions', { params: { page: 0, size: 20 } });
  });

  it('shows the error when the server refuses the history', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    mockApi({ editedAt: EDITED }, [], new ApiError(404, 'THREAD_NOT_FOUND', 'Thread not found.'));
    const user = userEvent.setup();

    renderPage();
    await user.click(await screen.findByRole('button', { name: /edited/ }));

    const dialog = await screen.findByRole('dialog', { name: 'Edit history of the first post' });
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('Thread not found.');
  });
});
