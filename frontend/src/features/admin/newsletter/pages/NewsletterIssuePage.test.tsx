import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../../shared/richtext/editor/RichTextEditor';
import type { NewsletterIssueView } from '../types';
import { NewsletterIssuePage } from './NewsletterIssuePage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

const admin = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['ADMIN'], perms: ['NEWSLETTER_SEND'], mfa: true };

const draft: NewsletterIssueView = {
  id: 'i1',
  subject: 'December notes',
  bodyHtml: '<p>Hello subscribers</p>',
  postId: null,
  status: 'DRAFT',
  recipientCount: 0,
  queuedCount: 0,
  sentCount: 0,
  failedCount: 0,
  startedAt: null,
  finishedAt: null,
  version: 2,
  createdAt: '2026-12-10T10:00:00Z',
  updatedAt: '2026-12-11T10:00:00Z',
};

const sending: NewsletterIssueView = {
  ...draft,
  status: 'SENDING',
  recipientCount: 100,
  queuedCount: 58,
  sentCount: 40,
  failedCount: 2,
  startedAt: '2026-12-11T11:00:00Z',
  version: 3,
};

function renderAt(path = '/admin/newsletter/i1') {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/admin/newsletter/:id" element={<NewsletterIssuePage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('NewsletterIssuePage', () => {
  it('opens the confirmation dialog and sends nothing when the administrator cancels', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: draft });
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderAt();

    await user.click(await screen.findByRole('button', { name: 'Send to subscribers' }));
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent('goes to every confirmed subscriber');
    expect(dialog).toHaveTextContent('cannot be undone');
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));

    expect(post).not.toHaveBeenCalled();
    expect(screen.getByLabelText('Subject')).toHaveValue('December notes');
  });

  it('starts the send and shows the recipient count when the administrator confirms', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: draft });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...sending, sentCount: 0 } });
    const user = userEvent.setup();
    renderAt();

    await user.click(await screen.findByRole('button', { name: 'Send to subscribers' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Send to subscribers' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/admin/newsletter/issues/i1/send'));
    expect(
      await screen.findByText('The send has started: 100 confirmed subscribers get this issue.'),
    ).toBeInTheDocument();
    expect(screen.getByText('0 of 100 sent')).toBeInTheDocument();
    // The draft form gives way to the progress: the issue is no longer editable.
    expect(screen.queryByLabelText('Subject')).toBeNull();
  });

  it('shows the error in the dialog when no subscriber has confirmed', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: draft });
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(409, 'NO_RECIPIENTS', errorMessage('NO_RECIPIENTS')));
    const user = userEvent.setup();
    renderAt();

    await user.click(await screen.findByRole('button', { name: 'Send to subscribers' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Send to subscribers' }));

    expect(await screen.findByText(errorMessage('NO_RECIPIENTS'))).toBeInTheDocument();
  });

  it('shows "n of m sent" with the failed count and polls every 5 seconds when the issue is sending', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const get = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValueOnce({ data: sending })
      .mockResolvedValue({ data: { ...sending, sentCount: 70, queuedCount: 28 } });
    renderAt();

    expect(await screen.findByText('40 of 100 sent')).toBeInTheDocument();
    expect(screen.getByText(/2 failed/)).toBeInTheDocument();
    expect(screen.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '40');
    expect(screen.queryByRole('button', { name: 'Send to subscribers' })).toBeNull();
    expect(screen.queryByLabelText('Subject')).toBeNull();

    await act(async () => {
      await vi.advanceTimersByTimeAsync(5000);
    });

    expect(await screen.findByText('70 of 100 sent')).toBeInTheDocument();
    expect(get).toHaveBeenCalledTimes(2);
  });

  it('shows the finish time and the final counts when the issue is sent', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: { ...sending, status: 'SENT', sentCount: 98, queuedCount: 0, finishedAt: '2026-12-11T12:00:00Z' },
    });
    renderAt();

    expect(await screen.findByText('98 of 100 sent')).toBeInTheDocument();
    expect(screen.getByText('Finished')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Sent' })).toBeInTheDocument();
  });

  it('confirms the test send when the server accepts it', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: draft });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: '' });
    const user = userEvent.setup();
    renderAt();

    await user.click(await screen.findByRole('button', { name: 'Send a test to me' }));

    expect(await screen.findByText('Test sent to your address')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/admin/newsletter/issues/i1/test');
  });

  it('shows the rate-limit message when too many tests were sent', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: draft });
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(429, 'RATE_LIMITED', errorMessage('RATE_LIMITED')));
    const user = userEvent.setup();
    renderAt();

    await user.click(await screen.findByRole('button', { name: 'Send a test to me' }));

    expect(await screen.findByText(errorMessage('RATE_LIMITED'))).toBeInTheDocument();
  });

  it('shows the preview in a sandboxed frame when the administrator asks for it', async () => {
    vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
      Promise.resolve({
        data: url.endsWith('/preview')
          ? { subject: 'December notes', html: '<p>Rendered</p>', text: 'Rendered' }
          : draft,
      }),
    );
    const user = userEvent.setup();
    renderAt();

    await user.click(await screen.findByRole('button', { name: 'Preview' }));

    const frame = await screen.findByTitle('HTML preview');
    expect(frame).toHaveAttribute('sandbox', '');
    expect(frame).toHaveAttribute('srcdoc', '<p>Rendered</p>');
    expect(screen.getByTestId('preview-subject')).toHaveTextContent('December notes');
  });

  it('saves the draft with its version and offers a reload when someone saved it first', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: draft });
    const put = vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(409, 'CONFLICT', errorMessage('CONFLICT')));
    const user = userEvent.setup();
    renderAt();

    const subject = await screen.findByLabelText('Subject');
    await user.clear(subject);
    await user.type(subject, 'January notes');
    expect(screen.getByRole('button', { name: 'Send to subscribers' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/admin/newsletter/issues/i1', {
        subject: 'January notes',
        bodyHtml: '<p>Hello subscribers</p>',
        version: 2,
      }),
    );
    expect(await screen.findByText(errorMessage('CONFLICT'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Load the latest version' })).toBeInTheDocument();
  });

  it('shows a message on the subject and sends nothing when the subject is too short', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: draft });
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderAt();

    const subject = await screen.findByLabelText('Subject');
    await user.clear(subject);
    await user.type(subject, 'Hi');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByText('Use at least 3 characters.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });
});
