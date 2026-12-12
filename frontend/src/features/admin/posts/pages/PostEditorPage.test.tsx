import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../../shared/richtext/editor/RichTextEditor';
import type { PostView } from '../types';
import { PostEditorPage } from './PostEditorPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

const author = { id: 'u1', handle: 'ann', displayName: 'Ann', roles: ['AUTHOR'], perms: ['POST_WRITE'], mfa: true };
const EXCERPT = 'How to test a breakout rule on ten years of gold prices without fooling yourself.';

const post: PostView = {
  id: 'p1',
  slug: 'socket-resets',
  title: 'Socket resets',
  excerpt: EXCERPT,
  kind: 'article',
  errorText: null,
  bodyHtml: '<p>Old body</p>',
  topics: [{ slug: 'python', name: 'Python' }],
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

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/admin/posts/new" element={<PostEditorPage />} />
          <Route path="/admin/posts/:id" element={<PostEditorPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: author }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('PostEditorPage', () => {
  it('creates a draft and opens it when the new-post form is valid', async () => {
    const created = { ...post, id: 'p9', title: 'Breakouts', bodyHtml: '<p>Hi</p>', version: 0 };
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: created });
    const user = userEvent.setup();
    renderAt('/admin/posts/new');

    await user.type(screen.getByLabelText('Title'), 'Breakouts');
    await user.type(screen.getByLabelText('Excerpt'), EXCERPT);
    await user.type(screen.getByLabelText('Topics'), 'Python{Enter}');
    await user.type(screen.getByLabelText('YouTube video'), 'https://youtu.be/dQw4w9WgXcQ');
    await user.type(screen.getByLabelText('Body'), '<p>Hi</p>');
    await user.click(screen.getByRole('button', { name: 'Create draft' }));

    await waitFor(() =>
      expect(send).toHaveBeenCalledWith('/api/v1/posts', {
        title: 'Breakouts',
        excerpt: EXCERPT,
        kind: 'article',
        errorText: null,
        bodyHtml: '<p>Hi</p>',
        topics: ['Python'],
        coverKey: null,
        coverAlt: null,
        youtubeId: 'dQw4w9WgXcQ',
        repoRef: null,
      }),
    );
    expect(await screen.findByRole('heading', { name: 'Edit post' })).toBeInTheDocument();
    expect(document.title).toBe('Edit post · EdgeFromZero');
  });

  it('shows the field messages and sends nothing when a gotcha has no error text', async () => {
    const send = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderAt('/admin/posts/new');

    await user.click(screen.getByLabelText('Kind'));
    await user.click(await screen.findByTitle('Gotcha'));
    await user.click(screen.getByRole('button', { name: 'Create draft' }));

    expect(await screen.findByText('A gotcha needs the error text.')).toBeInTheDocument();
    expect(screen.getByText('Enter a title.')).toBeInTheDocument();
    expect(screen.getByText('Add at least one topic.')).toBeInTheDocument();
    expect(send).not.toHaveBeenCalled();
  });

  it('saves the post with its version and shows the site as author when the author was deleted', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: post });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { ...post, title: 'Socket resets, fixed' } });
    const user = userEvent.setup();
    renderAt('/admin/posts/p1');

    const title = await screen.findByLabelText('Title');
    expect(screen.getByText(/by EdgeFromZero/)).toBeInTheDocument();
    await user.type(title, ', fixed');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith(
        '/api/v1/posts/p1',
        expect.objectContaining({ title: 'Socket resets, fixed', bodyHtml: '<p>Old body</p>', version: 3 }),
      ),
    );
    expect(await screen.findByText('The post is saved.')).toBeInTheDocument();
  });

  it('saves the cover picked in the dialog with its alt text when the author may upload images', async () => {
    useAuthStore.setState({ user: { ...author, perms: ['POST_WRITE', 'POST_IMAGE_UPLOAD'] } });
    const image = {
      id: 'i1',
      key: 'public/content/2026/a.png',
      url: '/media/content/2026/a.png',
      width: 8,
      height: 8,
      bytes: 10,
      alt: null,
      createdAt: '2026-12-10T10:00:00Z',
    };
    vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/api/v1/posts/images' ? [image] : post }),
    );
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: post });
    const user = userEvent.setup();
    renderAt('/admin/posts/p1');

    await user.click(await screen.findByRole('button', { name: 'Choose a cover…' }));
    await user.click(await screen.findByRole('button', { name: 'Use the image uploaded 2026-12-10' }));
    await user.type(screen.getByLabelText('Cover alt text', { selector: '#cover-dialog-alt' }), 'A chart');
    await user.click(screen.getByRole('button', { name: 'Use as cover' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith(
        '/api/v1/posts/p1',
        expect.objectContaining({ coverKey: 'public/content/2026/a.png', coverAlt: 'A chart' }),
      ),
    );
  });

  it('explains the conflict and loads the latest version when another save came first', async () => {
    const get = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValueOnce({ data: post })
      .mockResolvedValue({ data: { ...post, title: 'Their title', version: 4 } });
    vi.spyOn(apiClient, 'put').mockRejectedValue(
      new ApiError(409, 'POST_VERSION_CONFLICT', errorMessage('POST_VERSION_CONFLICT')),
    );
    const user = userEvent.setup();
    renderAt('/admin/posts/p1');

    await user.type(await screen.findByLabelText('Title'), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Someone saved this post after you opened it.');
    await user.click(screen.getByRole('button', { name: 'Load the latest version' }));

    await waitFor(() => expect(screen.getByLabelText('Title')).toHaveValue('Their title'));
    expect(get.mock.calls.filter(([url]) => url === '/api/v1/posts/p1')).toHaveLength(2);
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('shows the post read-only without a save button when it is in review', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { ...post, status: 'IN_REVIEW' } });
    renderAt('/admin/posts/p1');

    expect(await screen.findByText(/cannot be edited/)).toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Save' })).toBeNull();
    expect(screen.queryByRole('textbox', { name: 'Body' })).toBeNull();
    expect(screen.getByText('Old body')).toBeInTheDocument();
    expect(screen.getByText('In review')).toBeInTheDocument();
  });

  it('shows the not-found message when the post belongs to another author', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', errorMessage('NOT_FOUND')));

    renderAt('/admin/posts/p2');

    expect(await screen.findByRole('alert')).toHaveTextContent('We could not find what you asked for.');
  });

  it('shows the sent-back banner and reloads the form after a restore when the draft was sent back', async () => {
    const sentBack = { ...post, reviewComment: 'Shorten the intro.' };
    const restored = { ...sentBack, title: 'Socket resets, first', version: 4 };
    const revisions = {
      items: [
        {
          number: 1,
          reason: 'SUBMIT',
          title: 'Socket resets, first',
          createdAt: '2026-12-10T09:00:00Z',
          createdBy: null,
          hasReviewComment: true,
        },
      ],
      page: 0,
      size: 10,
      total: 1,
    };
    const revision = {
      number: 1,
      reason: 'SUBMIT',
      title: 'Socket resets, first',
      excerpt: EXCERPT,
      bodyHtml: '<p>First body</p>',
      reviewComment: 'Shorten the intro.',
      createdAt: '2026-12-10T09:00:00Z',
      createdBy: null,
    };
    vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
      Promise.resolve({
        data: url.endsWith('/revisions') ? revisions : url.endsWith('/revisions/1') ? revision : sentBack,
      }),
    );
    vi.spyOn(apiClient, 'post').mockResolvedValue({ data: restored });
    const user = userEvent.setup();
    renderAt('/admin/posts/p1');

    expect(await screen.findByText('Sent back')).toBeInTheDocument();
    expect(screen.getAllByText('Shorten the intro.')[0]).toBeInTheDocument();
    await user.click(await screen.findByRole('button', { name: 'View revision 1' }));
    const viewer = await screen.findByRole('dialog', { name: 'Revision 1' });
    await within(viewer).findByText('First body');
    await user.click(within(viewer).getByRole('button', { name: 'Restore' }));
    // Both dialogs share one test id, so the confirmation is found by its text.
    const confirm = (await screen.findByText(/replace the post/)).closest('[role="dialog"]') as HTMLElement;
    await user.click(within(confirm).getByRole('button', { name: 'Restore' }));

    await waitFor(() => expect(screen.getByLabelText('Title')).toHaveValue('Socket resets, first'));
  });
});
