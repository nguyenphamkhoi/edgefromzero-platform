import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore, type AuthUser } from '../../../../shared/auth/authStore';
import type { ActiveMute, HiddenContentItem, ModerationQueueItem } from '../types';
import { ModerationQueuePage } from './ModerationQueuePage';

// ADM-04: the tabs, the queue's filters and bulk dismissal, the hidden list with Restore, the muted list with Lift mute.

const QUEUE = '/api/v1/admin/moderation/queue';
const HIDDEN = '/api/v1/admin/moderation/hidden';
const MUTES = '/api/v1/admin/sanctions/mutes';

function staff(perms: string[]): AuthUser {
  return { id: 'mod', handle: 'mod', displayName: 'Mod', roles: ['MODERATOR'], perms, mfa: true };
}

const MODERATOR = staff(['MODERATION_QUEUE', 'FORUM_MODERATE', 'REPORT_READ', 'USER_MUTE', 'SANCTION_VIEW']);

function reported(targetId: string, snippet: string): ModerationQueueItem {
  return {
    kind: 'REPORT',
    targetType: 'REPLY',
    targetId,
    snippet,
    authorHandle: 'spammer',
    reportCount: 2,
    reasons: ['SPAM'],
    hidden: false,
    firstReportedAt: '2026-12-11T09:00:00Z',
  };
}

const spam = reported('r1', 'Buy my signals now');
const scam = reported('r2', 'Join my paid group');
const pending: ModerationQueueItem = { ...reported('r3', 'See this link'), kind: 'PENDING_APPROVAL', reasons: [] };

const hiddenReply: HiddenContentItem = {
  targetType: 'REPLY',
  targetId: 'h1',
  number: 7,
  replyNumber: 3,
  snippet: 'Hidden spam reply',
  authorHandle: 'spammer',
  openReports: 1,
  hiddenSince: '2026-12-11T10:00:00Z',
};

const mute: ActiveMute = {
  userId: 'u9',
  handle: 'spammer',
  displayName: 'Spammer',
  reason: 'Spam links in replies',
  until: '2026-12-20T00:00:00Z',
  issuedBy: 'mod',
  issuedAt: '2026-12-10T00:00:00Z',
};

function pageOf<T>(items: T[]) {
  return { items, page: 0, size: 20, total: items.length };
}

/** Answers the three lists; `lists` may be changed by a test to model the server after a mutation. */
function mockGet(lists: { queue?: ModerationQueueItem[]; hidden?: HiddenContentItem[]; mutes?: ActiveMute[] } = {}) {
  return vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
    if (url === QUEUE) return { data: pageOf(lists.queue ?? [spam, scam, pending]) };
    if (url === HIDDEN) return { data: pageOf(lists.hidden ?? [hiddenReply]) };
    if (url === MUTES) return { data: pageOf(lists.mutes ?? [mute]) };
    throw new Error(`Unexpected GET ${url}`);
  });
}

function calls(get: ReturnType<typeof mockGet>, url: string) {
  return get.mock.calls.filter(([called]) => called === url);
}

function Location() {
  const location = useLocation();
  return <output data-testid="location">{location.search}</output>;
}

function renderPage(entry = '/admin/moderation') {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const invalidate = vi.spyOn(queryClient, 'invalidateQueries');
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>
        <Routes>
          <Route
            path="/admin/moderation"
            element={
              <>
                <ModerationQueuePage />
                <Location />
              </>
            }
          />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return { invalidate };
}

function search(): URLSearchParams {
  return new URLSearchParams(screen.getByTestId('location').textContent ?? '');
}

async function choose(selectName: string, optionLabel: string) {
  fireEvent.mouseDown(screen.getByRole('combobox', { name: selectName }));
  const option = (await screen.findAllByTitle(optionLabel)).at(-1);
  if (!option) throw new Error(`No option ${optionLabel}`);
  fireEvent.click(option);
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('ModerationQueuePage', () => {
  it('puts the chosen filters into the URL and the request when filters are chosen', async () => {
    const get = mockGet();
    useAuthStore.setState({ user: MODERATOR });
    renderPage();
    await screen.findByText('Buy my signals now');

    await choose('Reason', 'Spam');
    await waitFor(() => expect(search().get('reason')).toBe('SPAM'));
    await choose('Sort', 'Most reported');
    await waitFor(() => expect(search().get('sort')).toBe('mostReported'));

    await waitFor(() =>
      expect(get).toHaveBeenLastCalledWith(QUEUE, {
        params: expect.objectContaining({ page: 0, size: 20, reason: 'SPAM', sort: 'mostReported' }),
      }),
    );
  });

  it('requests the filters of the URL and leaves out a value the server would refuse when the page opens', async () => {
    const get = mockGet();
    useAuthStore.setState({ user: MODERATOR });
    renderPage(
      '/admin/moderation?targetType=MEMBER&kind=REPORT&minReports=2&from=2026-12-01T00:00:00Z&to=2026-12-08T00:00:00Z&reason=NONSENSE',
    );

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith(QUEUE, {
        params: expect.objectContaining({
          targetType: 'MEMBER',
          kind: 'REPORT',
          minReports: 2,
          from: '2026-12-01T00:00:00Z',
          to: '2026-12-08T00:00:00Z',
          reason: undefined,
        }),
      }),
    );
    expect(screen.getByRole('spinbutton', { name: 'At least reports' })).toHaveValue('2');
  });

  it('clears every queue filter from the URL when Clear filters is pressed', async () => {
    mockGet();
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?reason=ABUSE&minReports=3&target=REPLY:r1');
    await screen.findByText('Buy my signals now');

    await userEvent.click(screen.getByRole('button', { name: 'Clear filters' }));

    await waitFor(() => expect(search().get('reason')).toBeNull());
    expect(search().get('minReports')).toBeNull();
    expect(search().get('target')).toBe('REPLY:r1');
  });

  it('confirms the count and lists the skipped with readable messages when the selection is dismissed', async () => {
    mockGet();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      data: { dismissed: 1, skipped: [{ targetType: 'REPLY', targetId: 'r2', code: 'REPORTS_ALREADY_DECIDED' }] },
    });
    useAuthStore.setState({ user: MODERATOR });
    const { invalidate } = renderPage();
    await screen.findByText('Buy my signals now');

    expect(screen.getByRole('checkbox', { name: 'Select See this link' })).toBeDisabled();
    await userEvent.click(screen.getByRole('button', { name: 'Select page' }));
    expect(screen.getByRole('checkbox', { name: 'Select Buy my signals now' })).toBeChecked();
    expect(screen.getByText('2 of at most 50 selected')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Dismiss selected' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/The open reports of 2 items will be closed/)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Dismiss 2 items' }));

    expect(post).toHaveBeenCalledWith(`${QUEUE}/dismiss`, {
      targets: [
        { targetType: 'REPLY', targetId: 'r1' },
        { targetType: 'REPLY', targetId: 'r2' },
      ],
    });
    expect(await screen.findByText('1 item dismissed, 1 skipped.')).toBeInTheDocument();
    expect(within(screen.getByRole('list', { name: 'Skipped items' })).getByRole('listitem')).toHaveTextContent(
      `Join my paid group: ${errorMessage('REPORTS_ALREADY_DECIDED')}`,
    );
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['admin', 'moderation', 'queue'] });
    expect(screen.getByText('0 of at most 50 selected')).toBeInTheDocument();
  });

  it('dismisses only the rows ticked one by one when single checkboxes are used', async () => {
    mockGet();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { dismissed: 1, skipped: [] } });
    useAuthStore.setState({ user: MODERATOR });
    renderPage();
    await screen.findByText('Buy my signals now');

    await userEvent.click(screen.getByRole('checkbox', { name: 'Select Join my paid group' }));
    await userEvent.click(screen.getByRole('button', { name: 'Dismiss selected' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Dismiss 1 item' }));

    expect(post).toHaveBeenCalledWith(`${QUEUE}/dismiss`, { targets: [{ targetType: 'REPLY', targetId: 'r2' }] });
    expect(await screen.findByText('1 item dismissed.')).toBeInTheDocument();
  });

  it('shows no selection or bulk dismissal when the reader lacks FORUM_MODERATE', async () => {
    mockGet();
    useAuthStore.setState({ user: staff(['MODERATION_QUEUE']) });
    renderPage();
    await screen.findByText('Buy my signals now');

    expect(screen.queryByRole('checkbox')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Dismiss selected' })).not.toBeInTheDocument();
  });

  it('opens the tab named in the URL and switches the URL when another tab is clicked', async () => {
    const get = mockGet();
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?tab=hidden');

    expect(await screen.findByRole('tab', { name: 'Hidden' })).toHaveAttribute('aria-selected', 'true');
    expect(await screen.findByRole('link', { name: 'Hidden spam reply' })).toHaveAttribute(
      'href',
      '/forum/t/7#reply-3',
    );
    expect(screen.getByRole('table')).toContainElement(screen.getByText('Hidden content', { selector: 'caption' }));
    expect(calls(get, QUEUE)).toHaveLength(0);

    await userEvent.click(screen.getByRole('tab', { name: 'Muted' }));

    await waitFor(() => expect(search().get('tab')).toBe('muted'));
    expect(await screen.findByText('Spam links in replies')).toBeInTheDocument();
  });

  it('moves between tabs with the arrow keys and opens one with Enter when the keyboard is used', async () => {
    const get = mockGet();
    useAuthStore.setState({ user: MODERATOR });
    renderPage();
    const queue = await screen.findByRole('tab', { name: 'Queue' });
    expect(queue).toHaveAttribute('aria-selected', 'true');

    queue.focus();
    await userEvent.keyboard('{ArrowRight}{Enter}');

    await waitFor(() => expect(search().get('tab')).toBe('hidden'));
    // While the keyboard moves the focus, the focused tab's name also tells its position ("Tab 2 of 3 Hidden").
    expect(screen.getByRole('tab', { name: /Hidden$/ })).toHaveAttribute('aria-selected', 'true');
    await waitFor(() => expect(calls(get, HIDDEN)).toHaveLength(1));
  });

  it('hides the Muted tab and never asks for mutes when the reader lacks SANCTION_VIEW', async () => {
    const get = mockGet();
    useAuthStore.setState({ user: staff(['MODERATION_QUEUE', 'FORUM_MODERATE']) });
    renderPage('/admin/moderation?tab=muted');

    expect(await screen.findByRole('tab', { name: 'Queue' })).toHaveAttribute('aria-selected', 'true');
    expect(screen.queryByRole('tab', { name: 'Muted' })).not.toBeInTheDocument();
    await screen.findByText('Buy my signals now');
    expect(calls(get, MUTES)).toHaveLength(0);
  });

  it('puts the hidden filters into the URL and the request when a type and a search are given', async () => {
    const get = mockGet();
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?tab=hidden');
    await screen.findByText('Hidden spam reply');

    await choose('Type', 'Replies');
    await userEvent.type(screen.getByRole('searchbox', { name: 'Search hidden content' }), 'signals{Enter}');

    await waitFor(() => expect(search().get('hiddenQ')).toBe('signals'));
    expect(search().get('hiddenType')).toBe('REPLY');
    await waitFor(() =>
      expect(get).toHaveBeenLastCalledWith(HIDDEN, {
        params: expect.objectContaining({ page: 0, size: 20, targetType: 'REPLY', q: 'signals' }),
      }),
    );
  });

  it('restores a hidden reply through its FRM-08 endpoint and drops the row when Restore is pressed', async () => {
    const lists: { hidden?: HiddenContentItem[] } = {};
    const get = mockGet(lists);
    const post = vi.spyOn(apiClient, 'post').mockImplementation(async () => {
      lists.hidden = [];
      return { data: {} };
    });
    useAuthStore.setState({ user: MODERATOR });
    const { invalidate } = renderPage('/admin/moderation?tab=hidden');

    await userEvent.click(await screen.findByRole('button', { name: 'Restore Hidden spam reply' }));

    expect(post).toHaveBeenCalledWith('/api/v1/admin/forum/threads/7/replies/3/restore');
    expect(await screen.findByText('Reply restored: everyone can see it again.')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText('Hidden spam reply')).not.toBeInTheDocument());
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['admin', 'moderation', 'hidden'] });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['admin', 'moderation', 'queue'], refetchType: 'none' });
    expect(calls(get, QUEUE)).toHaveLength(0);
  });

  it('restores a hidden thread through the thread endpoint when its Restore is pressed', async () => {
    mockGet({ hidden: [{ ...hiddenReply, targetType: 'THREAD', replyNumber: null, snippet: 'Hidden thread' }] });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: {} });
    useAuthStore.setState({ user: MODERATOR });
    renderPage('/admin/moderation?tab=hidden');

    await userEvent.click(await screen.findByRole('button', { name: 'Restore Hidden thread' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/admin/forum/threads/7/restore'));
  });

  it('lifts a mute through the IDN-16 endpoint and drops the row when Lift mute is confirmed', async () => {
    const lists: { mutes?: ActiveMute[] } = {};
    const get = mockGet(lists);
    const del = vi.spyOn(apiClient, 'delete').mockImplementation(async () => {
      lists.mutes = [];
      return { data: undefined };
    });
    useAuthStore.setState({ user: MODERATOR });
    const { invalidate } = renderPage('/admin/moderation?tab=muted');

    await userEvent.click(await screen.findByRole('button', { name: 'Lift mute of @spammer' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Lift mute' }));

    expect(del).toHaveBeenCalledWith('/api/v1/admin/users/u9/mute');
    expect(await screen.findByText('Mute of @spammer lifted.')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText('Spam links in replies')).not.toBeInTheDocument());
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['admin', 'moderation', 'mutes'] });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['admin', 'users'] });
    expect(calls(get, HIDDEN)).toHaveLength(0);
  });

  it('shows the muted list without Lift mute when the reader lacks USER_MUTE', async () => {
    mockGet();
    useAuthStore.setState({ user: staff(['MODERATION_QUEUE', 'SANCTION_VIEW']) });
    renderPage('/admin/moderation?tab=muted');

    expect(await screen.findByText('Spam links in replies')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Lift mute of @spammer' })).not.toBeInTheDocument();
  });
});
