import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../shared/richtext/editor/RichTextEditor';
import { member, otherAuthor, reply, replyPage, thread } from '../testData';
import type { ReplyView, ThreadView } from '../types';
import { ThreadPage } from './ThreadPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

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

function mockApi(view: ThreadView, replies: ReplyView[]) {
  vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) =>
    url.endsWith('/replies') ? { data: replyPage(replies) } : { data: view },
  );
  return vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { id: 'rep1' } });
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('ThreadPage reports', () => {
  it('reports the thread by its id when a member chooses Report on the first post', async () => {
    const post = mockApi(thread({ author: otherAuthor }), []);
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderPage();

    await userEvent.click(await screen.findByRole('button', { name: 'Report' }));
    await screen.findByRole('dialog', { name: 'Report this thread' });
    await userEvent.click(screen.getByRole('radio', { name: 'Off-topic' }));
    await userEvent.click(screen.getByRole('button', { name: 'Send report' }));

    expect(await screen.findByText('Thanks, a Moderator will look at it.')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/forum/reports', {
      targetType: 'THREAD',
      targetId: 't7',
      reason: 'OFF_TOPIC',
      text: undefined,
    });
  });

  it('offers Report only on the replies of others when the reader is a member', async () => {
    mockApi(thread(), [reply(1), reply(2, { author: otherAuthor })]);
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderPage();

    const own = await screen.findByRole('article', { name: 'Reply #1' });
    const other = screen.getByRole('article', { name: 'Reply #2' });
    expect(within(own).queryByRole('button', { name: 'Report' })).not.toBeInTheDocument();
    await userEvent.click(within(other).getByRole('button', { name: 'Report' }));
    expect(await screen.findByRole('dialog', { name: 'Report reply #2' })).toBeInTheDocument();
  });

  it('offers no Report when the reader is a guest', async () => {
    mockApi(thread({ author: otherAuthor }), [reply(1, { author: otherAuthor })]);
    renderPage();

    expect(await screen.findByRole('article', { name: 'Reply #1' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Report' })).not.toBeInTheDocument();
  });
});
