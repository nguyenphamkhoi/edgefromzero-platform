import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../shared/richtext/editor/RichTextEditor';
import { member, otherAuthor, reply, replyPage, thread } from '../testData';
import type { ReplyPage } from '../types';
import { ThreadPage } from './ThreadPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

const CREATED = Date.parse('2026-12-11T10:00:00Z');
const HOUR = 60 * 60 * 1000;
const PATH = '/forum/t/7/position-sizing-rules';

function renderAt(path = PATH) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/forum/t/:number/:slug?" element={<ThreadPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function mockApi(page: ReplyPage, overrides = {}) {
  const get = vi
    .spyOn(apiClient, 'get')
    .mockImplementation(async (url: string) =>
      url.endsWith('/replies') ? { data: page } : { data: thread({ replyCount: page.total, ...overrides }) },
    );
  const post = vi
    .spyOn(apiClient, 'post')
    .mockImplementation(async (url: string) =>
      url.endsWith('/replies') ? { data: reply(page.total + 1) } : { data: undefined },
    );
  return { get, post };
}

function select(element: Element) {
  const range = document.createRange();
  range.selectNodeContents(element);
  const selection = window.getSelection()!;
  selection.removeAllRanges();
  selection.addRange(range);
  fireEvent.mouseUp(element);
}

afterEach(() => {
  vi.restoreAllMocks();
  window.getSelection()?.removeAllRanges();
  useAuthStore.setState({ user: null });
});

describe('ThreadPage replies', () => {
  it('lists the replies with their anchors, a reply-to link and the deleted placeholder', async () => {
    mockApi(
      replyPage([
        reply(1, { deleted: true, author: null, bodyHtml: null }),
        reply(2, { replyToNumber: 1, author: otherAuthor, editedAt: '2026-12-11T11:00:00Z' }),
      ]),
    );

    renderAt();

    const second = await screen.findByRole('article', { name: 'Reply #2' });
    expect(second).toHaveAttribute('id', 'reply-2');
    expect(within(second).getByText('Reply 2 text')).toBeInTheDocument();
    expect(within(second).getByRole('link', { name: 'Bob' })).toHaveAttribute('href', '/members/bob_2');
    expect(within(second).getByRole('link', { name: 'reply to #1' })).toHaveAttribute(
      'href',
      '/forum/t/7/position-sizing-rules#reply-1',
    );
    expect(within(second).getByText(/edited/)).toBeInTheDocument();
    const first = screen.getByRole('article', { name: 'Reply #1' });
    expect(within(first).getByText('This reply was deleted.')).toBeInTheDocument();
    expect(within(first).queryByRole('button', { name: 'Reply' })).not.toBeInTheDocument();
  });

  it('shows Deleted member as the author when the account of the reply was deleted', async () => {
    mockApi(replyPage([reply(1, { author: null })]));

    renderAt();

    const first = await screen.findByRole('article', { name: 'Reply #1' });
    expect(within(first).getByText('Deleted member')).toBeInTheDocument();
    expect(within(first).queryByText('EdgeFromZero')).not.toBeInTheDocument();
  });

  it('shows the quote block of a reply with its author and link', async () => {
    mockApi(
      replyPage([
        reply(1, {
          bodyHtml:
            '<blockquote data-quote="ada" data-quote-link="/forum/t/7/position-sizing-rules"><p>Risk 1 %</p></blockquote>' +
            '<p>Agreed</p>',
        }),
      ]),
    );

    renderAt();

    expect(await screen.findByRole('link', { name: 'ada wrote:' })).toHaveAttribute(
      'href',
      '/forum/t/7/position-sizing-rules',
    );
    expect(screen.getByText('Risk 1 %')).toBeInTheDocument();
  });

  it('asks the next page when another page is chosen', async () => {
    const items = Array.from({ length: 20 }, (_, i) => reply(i + 1));
    const { get } = mockApi(replyPage(items, 25));

    renderAt();
    await screen.findByRole('article', { name: 'Reply #20' });
    await userEvent.click(screen.getByRole('button', { name: 'Page 2' }));

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('/api/v1/public/forum/threads/7/replies', { params: { page: 1, size: 20 } }),
    );
  });

  it('opens the page of the reply the address points to', async () => {
    const { get } = mockApi(replyPage([reply(21)], 21, 1));

    renderAt(`${PATH}#reply-21`);

    await screen.findByRole('article', { name: 'Reply #21' });
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/threads/7/replies', { params: { page: 1, size: 20 } });
  });

  it('shows Edit and Delete on own replies in the window, only Reply on others', async () => {
    mockApi(replyPage([reply(1), reply(2, { author: otherAuthor })]));
    vi.spyOn(Date, 'now').mockReturnValue(CREATED + 23 * HOUR);
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });

    renderAt();

    const own = await screen.findByRole('article', { name: 'Reply #1' });
    expect(within(own).getByRole('button', { name: 'Edit' })).toBeInTheDocument();
    expect(within(own).getByRole('button', { name: 'Delete' })).toBeInTheDocument();
    const other = screen.getByRole('article', { name: 'Reply #2' });
    expect(within(other).getByRole('button', { name: 'Reply' })).toBeInTheDocument();
    expect(within(other).queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
    expect(within(other).queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Post reply' })).toBeInTheDocument();
  });

  it('keeps Delete but hides Edit on own replies after 24 hours; a moderator edits others without Delete', async () => {
    mockApi(replyPage([reply(1), reply(2, { author: otherAuthor })]));
    vi.spyOn(Date, 'now').mockReturnValue(CREATED + 25 * HOUR);
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const { unmount } = renderAt();
    const own = await screen.findByRole('article', { name: 'Reply #1' });
    expect(within(own).queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
    expect(within(own).getByRole('button', { name: 'Delete' })).toBeInTheDocument();
    unmount();

    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE', 'FORUM_MODERATE'], 'mod') });
    renderAt();
    const other = await screen.findByRole('article', { name: 'Reply #2' });
    expect(within(other).getByRole('button', { name: 'Edit' })).toBeInTheDocument();
    expect(within(other).queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
  });

  it('offers guests a log-in link and no reply buttons', async () => {
    mockApi(replyPage([reply(1)]));

    renderAt();

    const first = await screen.findByRole('article', { name: 'Reply #1' });
    expect(within(first).queryByRole('button', { name: 'Reply' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Log in' })).toHaveAttribute(
      'href',
      '/login?next=%2Fforum%2Ft%2F7%2Fposition-sizing-rules',
    );
  });

  it('says a locked thread takes no replies to members', async () => {
    mockApi(replyPage([reply(1, { author: otherAuthor })]), { locked: true });
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });

    renderAt();

    await screen.findByRole('article', { name: 'Reply #1' });
    expect(screen.getByText('This thread is locked, so it takes no new replies.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Reply' })).not.toBeInTheDocument();
  });

  it('deletes an own reply after the confirmation', async () => {
    mockApi(replyPage([reply(1)]));
    const remove = vi.spyOn(apiClient, 'delete').mockResolvedValue({ data: undefined });
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderAt();

    const own = await screen.findByRole('article', { name: 'Reply #1' });
    await userEvent.click(within(own).getByRole('button', { name: 'Delete' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Yes, delete' }));

    await waitFor(() => expect(remove).toHaveBeenCalledWith('/api/v1/forum/threads/7/replies/1'));
  });

  it('inserts a quote block of the selected text into the composer when Quote is pressed', async () => {
    const { post } = mockApi(replyPage([reply(1, { author: otherAuthor })]));
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderAt();
    const first = await screen.findByRole('article', { name: 'Reply #1' });
    expect(await screen.findByRole('button', { name: 'Post reply' })).toBeInTheDocument();
    expect(within(first).queryByRole('button', { name: 'Quote' })).not.toBeInTheDocument();

    select(within(first).getByText('Reply 1 text'));
    fireEvent.click(within(first).getByRole('button', { name: 'Quote' }));

    const composer = await screen.findByLabelText('Reply');
    await waitFor(() =>
      expect(composer).toHaveValue(
        '<blockquote data-quote="bob_2" data-quote-link="/forum/t/7/position-sizing-rules#reply-1">' +
          '<p>Reply 1 text</p></blockquote><p></p>',
      ),
    );
    await userEvent.type(screen.getByLabelText('Reply'), 'I agree');
    await userEvent.click(screen.getByRole('button', { name: 'Post reply' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/forum/threads/7/replies', {
        bodyHtml: expect.stringContaining('data-quote="bob_2"') as unknown as string,
      }),
    );
  });

  it('answers a reply when Reply is pressed on it', async () => {
    const { post } = mockApi(replyPage([reply(1, { author: otherAuthor })]));
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderAt();

    const first = await screen.findByRole('article', { name: 'Reply #1' });
    await userEvent.click(within(first).getByRole('button', { name: 'Reply' }));
    expect(await screen.findByText('Replying to #1')).toBeInTheDocument();
    await userEvent.type(await screen.findByLabelText('Reply'), 'Thanks');
    await userEvent.click(screen.getByRole('button', { name: 'Post reply' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/forum/threads/7/replies', { bodyHtml: 'Thanks', replyToNumber: 1 }),
    );
  });
});
