import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../shared/richtext/editor/RichTextEditor';
import { PENDING_NOTICE } from '../antiSpam';
import { member, reply, thread } from '../testData';
import { ReplyComposer } from './ReplyComposer';

// The TipTap editor has its own tests; here a plain text area stands in for it, with an Image button when it may upload.
vi.mock('../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label, uploadImage }: RichTextEditorProps) => (
    <>
      <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
      {uploadImage && <button type="button">Image</button>}
    </>
  ),
}));

function renderComposer() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <ReplyComposer thread={thread()} replyTo={null} onClearReplyTo={() => {}} quote={null} onPosted={() => {}} />
    </QueryClientProvider>,
  );
}

function mockProfile(trustLevel: number) {
  vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { trustLevel } });
}

beforeEach(() => {
  useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('ReplyComposer', () => {
  it('shows the waiting notice when the posted reply waits for a Moderator', async () => {
    mockProfile(0);
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: reply(4, { pending: true }) });
    renderComposer();

    await userEvent.type(screen.getByLabelText('Reply'), '<p>See <a href="https://a.example">this</a></p>');
    await userEvent.click(screen.getByRole('button', { name: 'Post reply' }));

    expect(await screen.findByText(PENDING_NOTICE)).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/forum/threads/7/replies', {
      bodyHtml: '<p>See <a href="https://a.example">this</a></p>',
    });
  });

  it('shows no waiting notice when the posted reply is visible', async () => {
    mockProfile(1);
    vi.spyOn(apiClient, 'post').mockResolvedValue({ data: reply(4) });
    renderComposer();

    await userEvent.type(screen.getByLabelText('Reply'), 'Thanks');
    await userEvent.click(screen.getByRole('button', { name: 'Post reply' }));

    await screen.findByRole('button', { name: 'Post reply' });
    expect(screen.queryByText(PENDING_NOTICE)).not.toBeInTheDocument();
  });

  it('offers the image button and no link hint when the member is at trust level 1', async () => {
    mockProfile(1);
    renderComposer();

    expect(await screen.findByRole('button', { name: 'Image' })).toBeInTheDocument();
    expect(screen.queryByText(/more links? to this post/)).not.toBeInTheDocument();
  });

  it('hides the image button and shows the remaining links when the member is at trust level 0', async () => {
    mockProfile(0);
    renderComposer();

    expect(await screen.findByText(/You can add 2 more links to this post/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Image' })).not.toBeInTheDocument();
  });

  it('sends the honeypot when a bot fills it', async () => {
    mockProfile(0);
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: reply(4) });
    const { container } = renderComposer();

    const website = container.querySelector<HTMLInputElement>('input[name="website"]');
    expect(website).toHaveAttribute('tabindex', '-1');
    await userEvent.type(website as HTMLInputElement, 'https://spam.example');
    await userEvent.type(screen.getByLabelText('Reply'), 'Hello');
    await userEvent.click(screen.getByRole('button', { name: 'Post reply' }));

    await vi.waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/forum/threads/7/replies', {
        bodyHtml: 'Hello',
        website: 'https://spam.example',
      }),
    );
  });
});
