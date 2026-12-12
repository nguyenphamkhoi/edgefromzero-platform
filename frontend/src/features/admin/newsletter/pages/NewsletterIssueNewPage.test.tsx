import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../../shared/richtext/editor/RichTextEditor';
import type { NewsletterIssueView } from '../types';
import { NewsletterIssueNewPage } from './NewsletterIssueNewPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

const admin = {
  id: 'u1',
  handle: 'ada',
  displayName: 'Ada',
  roles: ['ADMIN'],
  perms: ['NEWSLETTER_SEND', 'POST_WRITE', 'POST_PUBLISH'],
  mfa: true,
};

const created: NewsletterIssueView = {
  id: 'i9',
  subject: 'January notes',
  bodyHtml: '<p>Hello</p>',
  postId: null,
  status: 'DRAFT',
  recipientCount: 0,
  queuedCount: 0,
  sentCount: 0,
  failedCount: 0,
  startedAt: null,
  finishedAt: null,
  version: 0,
  createdAt: '2026-12-11T10:00:00Z',
  updatedAt: '2026-12-11T10:00:00Z',
};

const posts = {
  items: [{ id: 'p1', title: 'Socket resets' }],
  page: 0,
  size: 20,
  total: 1,
};

function renderNew() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/admin/newsletter/new']}>
        <Routes>
          <Route path="/admin/newsletter/new" element={<NewsletterIssueNewPage />} />
          <Route path="/admin/newsletter/:id" element={<div>issue page</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('NewsletterIssueNewPage', () => {
  it('creates a draft and opens it when the subject and body are valid', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: posts });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: created });
    const user = userEvent.setup();
    renderNew();

    await user.type(screen.getByLabelText('Subject'), 'January notes');
    fireEvent.change(await screen.findByLabelText('Body'), { target: { value: '<p>Hello</p>' } });
    await user.click(screen.getByRole('button', { name: 'Create draft' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/admin/newsletter/issues', {
        subject: 'January notes',
        bodyHtml: '<p>Hello</p>',
      }),
    );
    expect(await screen.findByText('issue page')).toBeInTheDocument();
  });

  it('shows a message on the body and sends nothing when the body is empty', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: posts });
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderNew();

    await user.type(screen.getByLabelText('Subject'), 'January notes');
    await user.click(screen.getByRole('button', { name: 'Create draft' }));

    expect(await screen.findByText('Write the body of the issue.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('asks only for published posts in the picker when the page opens', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: posts });
    renderNew();

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('/api/v1/posts', {
        params: { scope: 'all', status: 'PUBLISHED', page: 0, size: 20 },
      }),
    );
    expect(screen.getByRole('button', { name: 'Start from this post' })).toBeDisabled();
  });

  it('shows the refusal when the chosen post is no longer published', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: posts });
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'POST_NOT_PUBLISHED', errorMessage('POST_NOT_PUBLISHED')),
    );
    const user = userEvent.setup();
    const { container } = renderNew();

    await user.click(screen.getByRole('combobox', { name: 'Start from a post' }));
    const option = await waitFor(() => {
      const found = container.ownerDocument.querySelector('.ant-select-item-option[title="Socket resets"]');
      expect(found).not.toBeNull();
      return found as HTMLElement;
    });
    await user.click(option);
    await user.click(screen.getByRole('button', { name: 'Start from this post' }));

    expect(await screen.findByText(errorMessage('POST_NOT_PUBLISHED'))).toBeInTheDocument();
  });

  it('hides the post picker when the member may not see every post', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['NEWSLETTER_SEND'] } });
    const get = vi.spyOn(apiClient, 'get');
    renderNew();

    expect(screen.queryByRole('button', { name: 'Start from this post' })).toBeNull();
    expect(get).not.toHaveBeenCalled();
  });
});
