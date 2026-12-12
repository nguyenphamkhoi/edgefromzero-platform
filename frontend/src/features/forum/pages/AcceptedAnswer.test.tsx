import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../shared/richtext/editor/RichTextEditor';
import { listItem, member, otherAuthor, reply, replyPage, strategy, thread } from '../testData';
import type { ReplyPage, ThreadView } from '../types';
import { CategoryPage } from './CategoryPage';
import { ThreadPage } from './ThreadPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

const PATH = '/forum/t/7/position-sizing-rules';
const QA = { id: 'c3', slug: 'questions', name: 'Questions', colour: '#16a34a', qaMode: true };
const ANSWER = {
  number: 2,
  author: otherAuthor,
  bodyHtml: '<p>Risk one percent.</p>',
  createdAt: '2026-12-11T11:00:00Z',
};

function renderAt(path = PATH) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/forum/t/:number/:slug?" element={<ThreadPage />} />
          <Route path="/forum/c/:slug" element={<CategoryPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const replies: ReplyPage = replyPage([
  reply(1, { deleted: true, author: null, bodyHtml: null }),
  reply(2, { author: otherAuthor, bodyHtml: '<p>Risk one percent.</p>' }),
  reply(3, { author: otherAuthor }),
]);

/** The thread page's two reads; `current` is what the thread read answers now (an accept changes it). */
function mockApi(initial: Partial<ThreadView>) {
  let current = thread({ category: QA, replyCount: replies.total, ...initial });
  const get = vi
    .spyOn(apiClient, 'get')
    .mockImplementation(async (url: string) => (url.endsWith('/replies') ? { data: replies } : { data: current }));
  vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
  const answer = (next: Partial<ThreadView>) => {
    current = { ...current, ...next };
    return current;
  };
  return { get, answer };
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('AcceptedAnswer', () => {
  it('shows Accept answer to the thread author on every shown reply in a Q&A category, and accepts one', async () => {
    const { answer } = mockApi({});
    const put = vi
      .spyOn(apiClient, 'put')
      .mockImplementation(async () => ({ data: answer({ solved: true, acceptedAnswer: ANSWER }) }));
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });

    renderAt();

    const second = await screen.findByRole('article', { name: 'Reply #2' });
    const deleted = screen.getByRole('article', { name: 'Reply #1' });
    expect(within(deleted).queryByRole('button', { name: 'Accept answer' })).not.toBeInTheDocument();
    expect(
      within(screen.getByRole('article', { name: 'Reply #3' })).getByRole('button', { name: 'Accept answer' }),
    ).toBeInTheDocument();
    await userEvent.click(within(second).getByRole('button', { name: 'Accept answer' }));

    expect(put).toHaveBeenCalledWith('/api/v1/forum/threads/7/accepted-answer', { replyNumber: 2 });
    const block = await screen.findByRole('region', { name: 'Accepted answer' });
    expect(within(block).getByText('Risk one percent.')).toBeInTheDocument();
    expect(within(second).getByRole('button', { name: 'Unaccept' })).toBeInTheDocument();
    expect(screen.getByText('Solved')).toBeInTheDocument();
  });

  it('shows the answer under the first post with its link, marks the reply and the header as solved', async () => {
    mockApi({ solved: true, acceptedAnswer: ANSWER });

    renderAt();

    const block = await screen.findByRole('region', { name: 'Accepted answer' });
    expect(within(block).getByRole('link', { name: 'Go to reply #2' })).toHaveAttribute('href', `${PATH}#reply-2`);
    expect(within(block).getByRole('link', { name: 'Bob' })).toHaveAttribute('href', '/members/bob_2');
    expect(screen.getByText('Solved')).toBeInTheDocument();
    const second = await screen.findByRole('article', { name: 'Reply #2' });
    expect(within(second).getByText('Accepted answer')).toBeInTheDocument();
    expect(within(screen.getByRole('article', { name: 'Reply #3' })).queryByText('Accepted answer')).toBeNull();
    // A guest sees the answer but no button.
    expect(screen.queryByRole('button', { name: /Accept answer|Unaccept/ })).not.toBeInTheDocument();
  });

  it('lets a moderator unaccept the answer on another member’s thread', async () => {
    const { answer } = mockApi({ solved: true, acceptedAnswer: ANSWER, author: otherAuthor });
    const remove = vi.spyOn(apiClient, 'delete').mockImplementation(async () => {
      answer({ solved: false, acceptedAnswer: null });
      return { data: undefined };
    });
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE', 'FORUM_MODERATE'], 'mod') });

    renderAt();

    const second = await screen.findByRole('article', { name: 'Reply #2' });
    await userEvent.click(within(second).getByRole('button', { name: 'Unaccept' }));

    expect(remove).toHaveBeenCalledWith('/api/v1/forum/threads/7/accepted-answer');
    await waitFor(() => expect(screen.queryByRole('region', { name: 'Accepted answer' })).not.toBeInTheDocument());
    expect(within(second).getByRole('button', { name: 'Accept answer' })).toBeInTheDocument();
  });

  it('hides the buttons from a member who did not start the thread', async () => {
    mockApi({ author: otherAuthor });
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });

    renderAt();

    await screen.findByRole('article', { name: 'Reply #2' });
    expect(screen.queryByRole('button', { name: 'Accept answer' })).not.toBeInTheDocument();
  });

  it('hides the buttons outside a Q&A category but keeps an answer accepted before', async () => {
    mockApi({ category: { ...QA, qaMode: false }, solved: true, acceptedAnswer: ANSWER });
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE', 'FORUM_MODERATE']) });

    renderAt();

    await screen.findByRole('article', { name: 'Reply #2' });
    expect(screen.getByRole('region', { name: 'Accepted answer' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Accept answer|Unaccept/ })).not.toBeInTheDocument();
  });

  it('shows the refusal next to the button when accepting fails', async () => {
    mockApi({});
    vi.spyOn(apiClient, 'put').mockRejectedValue(
      new ApiError(409, 'NOT_A_QA_CATEGORY', errorMessage('NOT_A_QA_CATEGORY')),
    );
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });

    renderAt();

    const third = await screen.findByRole('article', { name: 'Reply #3' });
    await userEvent.click(within(third).getByRole('button', { name: 'Accept answer' }));

    expect(await within(third).findByRole('alert')).toHaveTextContent(
      'Answers can be accepted in question-and-answer categories only.',
    );
  });

  it('shows the Solved badge on a solved thread in the list', async () => {
    vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/v1/public/forum/categories') return { data: [strategy] };
      if (url === '/api/v1/public/forum/tags') return { data: [] };
      return {
        data: {
          items: [{ ...listItem(1, 'A solved question'), solved: true }, listItem(2, 'An open question')],
          page: 0,
          size: 20,
          total: 2,
        },
      };
    });

    renderAt('/forum/c/strategy');

    await screen.findByRole('link', { name: 'A solved question' });
    expect(screen.getAllByText('Solved')).toHaveLength(1);
  });
});
