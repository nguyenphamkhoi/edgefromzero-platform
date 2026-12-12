import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../shared/richtext/editor/RichTextEditor';
import { member, news, strategy } from '../testData';
import { NewThreadPage } from './NewThreadPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label, uploadImage }: RichTextEditorProps) => (
    <>
      <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
      {uploadImage && <button type="button">Image</button>}
    </>
  ),
}));

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/forum/new" element={<NewThreadPage />} />
          <Route path="/forum/t/:number/:slug" element={<div>thread page</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
  vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [strategy, news] });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('NewThreadPage', () => {
  it('shows the field errors and sends nothing when the title is short and the post empty', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderAt('/forum/new?category=strategy');

    await userEvent.type(await screen.findByLabelText('Title'), 'Too short');
    await userEvent.click(screen.getByRole('button', { name: 'Post thread' }));

    expect(await screen.findByText('Use at least 10 characters.')).toBeInTheDocument();
    expect(screen.getByText('Write the first post.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('starts the thread in the chosen category and opens it when the form is valid', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { number: 12, slug: 'my-first-thread' } });
    renderAt('/forum/new?category=strategy');

    await userEvent.type(await screen.findByLabelText('Title'), '  My first   thread ');
    await userEvent.type(screen.getByLabelText('Post'), '<p>Hello</p>');
    await userEvent.click(screen.getByRole('button', { name: 'Post thread' }));

    expect(await screen.findByText('thread page')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/forum/threads', {
      categoryId: 'c1',
      title: 'My first thread',
      bodyHtml: '<p>Hello</p>',
    });
  });

  it('asks for a category when the address names none', async () => {
    renderAt('/forum/new');

    await userEvent.type(await screen.findByLabelText('Title'), 'A long enough title');
    await userEvent.type(screen.getByLabelText('Post'), 'Hello');
    await userEvent.click(screen.getByRole('button', { name: 'Post thread' }));

    expect(await screen.findByText('Choose a category.')).toBeInTheDocument();
  });

  it('shows the server message when the member is muted', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(403, 'MEMBER_MUTED', errorMessage('MEMBER_MUTED')));
    renderAt('/forum/new?category=strategy');

    await userEvent.type(await screen.findByLabelText('Title'), 'A long enough title');
    await userEvent.type(screen.getByLabelText('Post'), 'Hello');
    await userEvent.click(screen.getByRole('button', { name: 'Post thread' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(errorMessage('MEMBER_MUTED'));
  });

  it('offers the image button when the member is at trust level 1', async () => {
    vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) =>
      url === '/api/v1/me' ? { data: { trustLevel: 1 } } : { data: [strategy, news] },
    );
    renderAt('/forum/new?category=strategy');

    expect(await screen.findByRole('button', { name: 'Image' })).toBeInTheDocument();
  });

  it('hides the image button and shows the remaining links when the member is at trust level 0', async () => {
    vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) =>
      url === '/api/v1/me' ? { data: { trustLevel: 0 } } : { data: [strategy, news] },
    );
    renderAt('/forum/new?category=strategy');

    expect(await screen.findByText(/You can add 2 more links to this post/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Image' })).not.toBeInTheDocument();
  });
});
