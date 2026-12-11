import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../shared/richtext/editor/RichTextEditor';
import { member, reply, replyPage, thread } from '../testData';
import type { ReplyView, ThreadView } from '../types';
import { ThreadPage } from './ThreadPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

const MODERATOR = member(['FORUM_PARTICIPATE', 'FORUM_MODERATE'], 'mod');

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

function mockApi(view: ThreadView, replies: ReplyView[] = []) {
  vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) =>
    url.endsWith('/replies') ? { data: replyPage(replies) } : { data: view },
  );
  return vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('ThreadPage moderation', () => {
  it('shows no moderation tools when the reader is a member or a guest', async () => {
    mockApi(thread(), [reply(1)]);
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const { unmount } = renderPage();
    expect(await screen.findByRole('article', { name: 'Reply #1' })).toBeInTheDocument();
    expect(screen.queryByRole('toolbar', { name: 'Moderation' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Hide…' })).not.toBeInTheDocument();
    unmount();

    useAuthStore.setState({ user: null });
    renderPage();
    expect(await screen.findByRole('article', { name: 'Reply #1' })).toBeInTheDocument();
    expect(screen.queryByRole('toolbar', { name: 'Moderation' })).not.toBeInTheDocument();
  });

  it('shows the moderation tools and a Hide button per reply when the reader is a moderator', async () => {
    mockApi(thread(), [reply(1)]);
    useAuthStore.setState({ user: MODERATOR });
    renderPage();

    expect(await screen.findByRole('toolbar', { name: 'Moderation' })).toBeInTheDocument();
    const replyItem = await screen.findByRole('article', { name: 'Reply #1' });
    expect(await within(replyItem).findByRole('button', { name: 'Hide…' })).toBeInTheDocument();
  });

  it('shows the Hidden banner and Restore when the thread is hidden', async () => {
    mockApi(thread({ hidden: true }));
    useAuthStore.setState({ user: MODERATOR });
    renderPage();

    expect(await screen.findByText('Members do not see this thread; moderators can restore it.')).toBeInTheDocument();
    const toolbar = await screen.findByRole('toolbar', { name: 'Moderation' });
    expect(within(toolbar).getByRole('button', { name: 'Restore' })).toBeInTheDocument();
  });

  it('shows the Hidden banner on a hidden reply and restores it when Restore is pressed', async () => {
    const post = mockApi(thread(), [reply(1), reply(2, { hidden: true })]);
    useAuthStore.setState({ user: MODERATOR });
    renderPage();

    const hidden = await screen.findByRole('article', { name: 'Reply #2' });
    expect(within(hidden).getByText('Members do not see this reply; moderators can restore it.')).toBeInTheDocument();
    expect(
      within(screen.getByRole('article', { name: 'Reply #1' })).queryByText(/Members do not see/),
    ).not.toBeInTheDocument();
    await userEvent.click(await within(hidden).findByRole('button', { name: 'Restore' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/admin/forum/threads/7/replies/2/restore'));
  });

  it('hides a reply without a reason when the reply hide dialog is saved empty', async () => {
    const post = mockApi(thread(), [reply(1)]);
    useAuthStore.setState({ user: MODERATOR });
    renderPage();

    const item = await screen.findByRole('article', { name: 'Reply #1' });
    await userEvent.click(await within(item).findByRole('button', { name: 'Hide…' }));
    const dialog = await screen.findByRole('dialog', { name: 'Hide reply #1' });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Hide' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/admin/forum/threads/7/replies/1/hide', {}));
  });
});
