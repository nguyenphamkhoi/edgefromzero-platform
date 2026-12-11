import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { DeadLetterDetail, DeadLetterPage, DeliveryPage } from '../types';
import { EmailHealthPage } from './EmailHealthPage';

const admin = { id: 'u1', handle: 'root', displayName: 'Root', roles: ['ADMIN'], perms: ['EMAIL_HEALTH'], mfa: true };

const deliveries: DeliveryPage = {
  page: 0,
  size: 25,
  total: 1,
  items: [
    {
      id: 'd1',
      toAddress: 'a***@example.com',
      userId: null,
      templateCode: 'forum-reply',
      priority: 'NOTIFICATION',
      status: 'FAILED',
      attempts: 5,
      lastError: 'MailSendException: refused',
      nextAttemptAt: '2026-12-10T10:00:00Z',
      createdAt: '2026-12-10T09:00:00Z',
    },
  ],
};

const deadLetters: DeadLetterPage = {
  page: 0,
  size: 25,
  total: 2,
  items: [
    {
      id: 'l1',
      module: 'forum',
      eventId: 'e1',
      subscriber: 'notification.forum-reply',
      eventType: 'forum.reply.created',
      status: 'DEAD',
      error: 'IllegalStateException: boom',
      sensitive: false,
      createdAt: '2026-12-10T09:00:00Z',
      redrivenAt: null,
    },
    {
      id: 'l2',
      module: 'identity',
      eventId: 'e2',
      subscriber: 'notification.registration',
      eventType: 'identity.user.registered',
      status: 'DEAD',
      error: 'IllegalStateException: smtp down',
      sensitive: true,
      createdAt: '2026-12-10T08:00:00Z',
      redrivenAt: null,
    },
  ],
};

const detail: DeadLetterDetail = {
  ...deadLetters.items[0]!,
  error: 'IllegalStateException: boom <b>full</b>',
  envelope: { type: 'forum.reply.created', payload: { replyId: '9' } },
};

function mockGet() {
  return vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/v1/admin/email-deliveries') return { data: deliveries };
    if (url === '/api/v1/admin/dead-letters') return { data: deadLetters };
    if (url === '/api/v1/admin/dead-letters/forum/l1') return { data: detail };
    throw new Error(`unexpected ${url}`);
  });
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <EmailHealthPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('EmailHealthPage', () => {
  it('lists the failed emails with masked addresses and sets the title when the member holds EMAIL_HEALTH', async () => {
    const get = mockGet();

    renderPage();

    expect(await screen.findByText('a***@example.com')).toBeInTheDocument();
    expect(screen.getByText('MailSendException: refused')).toBeInTheDocument();
    expect(document.title).toBe('Email and events · EdgeFromZero');
    expect(get).toHaveBeenCalledWith(
      '/api/v1/admin/email-deliveries',
      expect.objectContaining({ params: expect.objectContaining({ status: 'FAILED', page: 0, size: 25 }) }),
    );
  });

  it('retries a failed email after the confirmation and reloads the list', async () => {
    const get = mockGet();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: {} });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('a***@example.com');
    const calls = get.mock.calls.length;

    await user.click(screen.getByRole('button', { name: 'Retry' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Retry' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/admin/email-deliveries/d1/retry'));
    await waitFor(() => expect(get.mock.calls.length).toBeGreaterThan(calls));
  });

  it('shows the server refusal in the dialog when a retry conflicts', async () => {
    mockGet();
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'DELIVERY_STATE_INVALID', errorMessage('DELIVERY_STATE_INVALID')),
    );
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('a***@example.com');

    await user.click(screen.getByRole('button', { name: 'Discard' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Discard' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(errorMessage('DELIVERY_STATE_INVALID'));
  });

  it('lists the dead letters and offers no re-drive for a sensitive one when the tab is opened', async () => {
    mockGet();
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('tab', { name: /Dead letters/ }));

    expect(await screen.findByText('forum.reply.created')).toBeInTheDocument();
    expect(screen.getByText('identity.user.registered')).toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: 'Re-drive' })).toHaveLength(1);
    expect(screen.getByText('Cannot be re-driven')).toBeInTheDocument();
  });

  it('shows the full error and the envelope as plain text when Details is pressed', async () => {
    mockGet();
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByRole('tab', { name: /Dead letters/ }));
    await screen.findByText('forum.reply.created');

    await user.click(screen.getAllByRole('button', { name: 'Details' })[0]!);

    expect(await screen.findByTestId('dead-letter-envelope')).toHaveTextContent('"replyId": "9"');
    expect(screen.getByTestId('dead-letter-error')).toHaveTextContent('<b>full</b>');
    expect(screen.getByTestId('dead-letter-error').querySelector('b')).toBeNull();
  });

  it('re-drives a dead letter after the confirmation', async () => {
    mockGet();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: {} });
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByRole('tab', { name: /Dead letters/ }));
    await screen.findByText('forum.reply.created');

    await user.click(screen.getByRole('button', { name: 'Re-drive' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Re-drive' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/admin/dead-letters/forum/l1/redrive'));
  });

  it('shows no tabs and sends no request when the member lacks EMAIL_HEALTH', () => {
    useAuthStore.setState({ user: { ...admin, perms: [] } });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not see email and event health.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
