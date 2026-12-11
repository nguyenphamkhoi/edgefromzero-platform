import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import dayjs from 'dayjs';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore, type AuthUser } from '../../../../shared/auth/authStore';
import type { ModerationQueueDetail, ModerationQueueItem, ModerationQueuePage as QueuePage } from '../types';
import { ModerationQueuePage } from './ModerationQueuePage';

const QUEUE = '/api/v1/admin/moderation/queue';

function staff(perms: string[]): AuthUser {
  return { id: 'mod', handle: 'mod', displayName: 'Mod', roles: ['MODERATOR'], perms, mfa: true };
}

const MODERATOR = staff(['MODERATION_QUEUE', 'FORUM_MODERATE', 'REPORT_READ', 'USER_MUTE']);

const queueItem: ModerationQueueItem = {
  kind: 'REPORT',
  targetType: 'REPLY',
  targetId: 'r1',
  snippet: 'Buy my signals now',
  authorHandle: 'spammer',
  reportCount: 2,
  reasons: ['SPAM', 'OTHER'],
  hidden: false,
  firstReportedAt: '2026-12-11T09:00:00Z',
};

function detail(overrides: Partial<ModerationQueueDetail['target']> = {}): ModerationQueueDetail {
  return {
    kind: 'REPORT',
    targetType: 'REPLY',
    targetId: 'r1',
    target: {
      state: 'VISIBLE',
      threadNumber: 7,
      threadSlug: 'position-sizing-rules',
      replyNumber: 3,
      title: 'Position sizing rules',
      bodyHtml: '<p>Buy my signals now</p>',
      createdAt: '2026-12-11T08:00:00Z',
      authorId: 'u9',
      authorHandle: 'spammer',
      authorDisplayName: 'Spammer',
      authorMutedUntil: null,
      ...overrides,
    },
    reports: [
      {
        id: 'rep1',
        reason: 'SPAM',
        text: null,
        reporterId: 'u1',
        reporterHandle: 'ada',
        createdAt: '2026-12-11T09:00:00Z',
        hidTarget: false,
      },
      {
        id: 'rep2',
        reason: 'OTHER',
        text: '<b>links to a scam</b>',
        reporterId: 'u2',
        reporterHandle: 'bob',
        createdAt: '2026-12-11T09:30:00Z',
        hidTarget: false,
      },
    ],
  };
}

function mockGet(item: ModerationQueueDetail = detail()) {
  const page: QueuePage = { items: [queueItem], page: 0, size: 20, total: 1 };
  return vi
    .spyOn(apiClient, 'get')
    .mockImplementation(async (url: string) => (url === QUEUE ? { data: page } : { data: item }));
}

function renderPage(entry = '/admin/moderation') {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>
        <Routes>
          <Route path="/admin/moderation" element={<ModerationQueuePage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('ModerationQueuePage', () => {
  it('lists the queue and opens an item with its content and reports when Open is pressed', async () => {
    const get = mockGet();
    useAuthStore.setState({ user: MODERATOR });
    renderPage();

    await userEvent.click(await screen.findByRole('button', { name: 'Open Buy my signals now' }));

    const drawer = await screen.findByRole('dialog', { name: 'Reported content' });
    expect(await within(drawer).findByRole('link', { name: 'Reply #3 in Position sizing rules' })).toHaveAttribute(
      'href',
      '/forum/t/7/position-sizing-rules#reply-3',
    );
    expect(within(drawer).getByText('Reported by @bob')).toBeInTheDocument();
    expect(within(drawer).getByText('<b>links to a scam</b>')).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith(`${QUEUE}/REPLY/r1`);
  });

  it('filters the queue by target type when a type is chosen', async () => {
    const get = mockGet();
    useAuthStore.setState({ user: MODERATOR });
    renderPage();

    await screen.findByRole('radio', { name: 'Members' });
    await userEvent.click(screen.getByText('Members'));

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith(QUEUE, { params: { page: 0, size: 20, targetType: 'MEMBER' } }),
    );
  });

  it('dismisses the reports of the item named by the notification link and reports the closed count', async () => {
    mockGet();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { decision: 'DISMISS', closedReports: 2 } });
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?target=REPLY:r1');

    const drawer = await screen.findByRole('dialog', { name: 'Reported content' });
    await userEvent.click(await within(drawer).findByRole('button', { name: 'Dismiss' }));

    expect(await screen.findByText('Decision saved: 2 reports closed.')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith(`${QUEUE}/REPLY/r1/decision`, { decision: 'DISMISS', banRequest: undefined });
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Reported content' })).not.toBeInTheDocument());
  });

  it('shows the error and keeps the item open when another moderator decided first', async () => {
    mockGet();
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'REPORTS_ALREADY_DECIDED', errorMessage('REPORTS_ALREADY_DECIDED')),
    );
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?target=REPLY:r1');

    const drawer = await screen.findByRole('dialog', { name: 'Reported content' });
    await userEvent.click(await within(drawer).findByRole('button', { name: 'Hide' }));

    expect(await within(drawer).findByRole('alert')).toHaveTextContent(errorMessage('REPORTS_ALREADY_DECIDED'));
  });

  it('sends a ban request with the decision and disables Dismiss when Request a ban is ticked', async () => {
    mockGet(detail({ authorMutedUntil: '2099-01-01T00:00:00Z' }));
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { decision: 'MUTE_AUTHOR', closedReports: 2 } });
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?target=REPLY:r1');

    const drawer = await screen.findByRole('dialog', { name: 'Reported content' });
    await userEvent.click(await within(drawer).findByRole('checkbox', { name: 'Request a ban' }));
    expect(within(drawer).getByRole('button', { name: 'Dismiss' })).toBeDisabled();
    await userEvent.click(within(drawer).getByRole('button', { name: 'Mute author' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith(`${QUEUE}/REPLY/r1/decision`, { decision: 'MUTE_AUTHOR', banRequest: true }),
    );
  });

  it('mutes the author through the mute dialog first, then decides Mute author', async () => {
    mockGet();
    const post = vi
      .spyOn(apiClient, 'post')
      .mockImplementation(async (url: string) =>
        url.endsWith('/decision') ? { data: { decision: 'MUTE_AUTHOR', closedReports: 2 } } : { data: {} },
      );
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?target=REPLY:r1');

    const drawer = await screen.findByRole('dialog', { name: 'Reported content' });
    await userEvent.click(await within(drawer).findByRole('button', { name: 'Mute author…' }));
    // Ant Design gives every dialog the same title id in tests, so the mute dialog is found by its body.
    const mute = (await screen.findByLabelText('Reason')).closest('.ant-modal') as HTMLElement;
    await userEvent.type(within(mute).getByLabelText('Reason'), 'Spam links in replies');
    const until = within(mute).getByLabelText('Until');
    fireEvent.mouseDown(until);
    fireEvent.change(until, { target: { value: dayjs().add(7, 'day').format('YYYY-MM-DD HH:mm:ss') } });
    fireEvent.keyDown(until, { key: 'Enter', code: 'Enter' });
    await userEvent.click(within(mute).getByRole('button', { name: 'Mute account' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith(`${QUEUE}/REPLY/r1/decision`, {
        decision: 'MUTE_AUTHOR',
        banRequest: undefined,
      }),
    );
    expect(post).toHaveBeenCalledWith(
      '/api/v1/admin/users/u9/mute',
      expect.objectContaining({ reason: 'Spam links in replies' }),
    );
    expect(post.mock.calls[0]?.[0]).toBe('/api/v1/admin/users/u9/mute');
  });

  it('offers only Dismiss and Mute author when the target is a member', async () => {
    mockGet({
      ...detail(),
      targetType: 'MEMBER',
      targetId: 'u9',
      target: {
        ...detail().target,
        threadNumber: null,
        threadSlug: null,
        replyNumber: null,
        title: null,
        bodyHtml: null,
      },
    });
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?target=MEMBER:u9');

    const drawer = await screen.findByRole('dialog', { name: 'Reported content' });
    expect(await within(drawer).findByRole('button', { name: 'Dismiss' })).toBeInTheDocument();
    expect(within(drawer).getByRole('button', { name: 'Mute author…' })).toBeInTheDocument();
    expect(within(drawer).queryByRole('button', { name: 'Hide' })).not.toBeInTheDocument();
    expect(within(drawer).queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
  });

  it('shows the content but no decision when the reader has the queue without FORUM_MODERATE', async () => {
    mockGet();
    useAuthStore.setState({ user: staff(['MODERATION_QUEUE']) });
    renderPage('/admin/moderation?target=REPLY:r1');

    const drawer = await screen.findByRole('dialog', { name: 'Reported content' });
    expect(await within(drawer).findByText('Open reports (2)')).toBeInTheDocument();
    expect(within(drawer).queryByRole('button', { name: 'Dismiss' })).not.toBeInTheDocument();
  });

  it('shows a notice instead of the queue when the reader lacks MODERATION_QUEUE', () => {
    useAuthStore.setState({ user: staff(['POST_WRITE']) });
    renderPage();

    expect(screen.getByText('You may not open the moderation queue.')).toBeInTheDocument();
  });

  it('approves a post that waits for approval from its row and says so when Approve is pressed', async () => {
    const pendingItem: ModerationQueueItem = {
      ...queueItem,
      kind: 'PENDING_APPROVAL',
      targetId: 'r9',
      snippet: 'See this link',
      reportCount: 0,
      reasons: [],
    };
    const page: QueuePage = { items: [pendingItem], page: 0, size: 20, total: 1 };
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
    useAuthStore.setState({ user: MODERATOR });
    renderPage();

    expect(await screen.findByText('Waiting for approval')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Approve See this link' }));

    expect(await screen.findByText('Post approved: everyone can see it now.')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/admin/moderation/pending/REPLY/r9/approve');
  });

  it('rejects a post that waits for approval from its drawer after the confirmation', async () => {
    mockGet({ ...detail({ state: 'PENDING_APPROVAL' }), kind: 'PENDING_APPROVAL', reports: [] });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?target=REPLY:r1');

    const drawer = await screen.findByRole('dialog', { name: 'Reported content' });
    await userEvent.click(await within(drawer).findByRole('button', { name: 'Reject this post' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Yes, reject' }));

    expect(await screen.findByText('Post rejected and deleted.')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/admin/moderation/pending/REPLY/r1/reject');
  });

  it('shows no Approve button when the member only reads the queue', async () => {
    const pendingItem: ModerationQueueItem = { ...queueItem, kind: 'PENDING_APPROVAL', reportCount: 0, reasons: [] };
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { items: [pendingItem], page: 0, size: 20, total: 1 } });
    useAuthStore.setState({ user: staff(['MODERATION_QUEUE']) });
    renderPage();

    expect(await screen.findByText('Waiting for approval')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Approve/ })).not.toBeInTheDocument();
  });
});
