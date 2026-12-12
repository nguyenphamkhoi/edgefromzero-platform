import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { AxiosRequestConfig } from 'axios';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import type { ActivityItem, ActivityPage, MemberForumSummary } from '../types';
import { MemberActivityTabs } from './MemberActivityTabs';

const SUMMARY: MemberForumSummary = {
  threads: 2,
  replies: 1,
  reactionsReceived: { total: 5, byKind: { thumbs_up: 3, heart: 2, target: 0, bulb: 0, laugh: 0 } },
  acceptedAnswers: 1,
};

const THREAD: ActivityItem = {
  kind: 'THREAD',
  threadNumber: 12,
  threadSlug: 'which-stop-do-you-use',
  threadTitle: 'Which stop do you use',
  replyNumber: null,
  excerpt: 'I place my stop under the last swing low.',
  createdAt: '2026-12-05T10:00:00Z',
  reactionCount: 3,
};

const REPLY: ActivityItem = {
  kind: 'REPLY',
  threadNumber: 7,
  threadSlug: 'risk-per-trade',
  threadTitle: 'Risk per trade',
  replyNumber: 4,
  excerpt: 'One percent works for me.',
  createdAt: '2026-12-06T10:00:00Z',
  reactionCount: 1,
};

function page(items: ActivityItem[], total = items.length): ActivityPage {
  return { items, page: 0, size: 20, total };
}

/** Answers the summary and each list by its `kind`; records the list requests. */
function mockApi(lists: Partial<Record<string, ActivityPage>>) {
  return vi.spyOn(apiClient, 'get').mockImplementation((url: string, config?: AxiosRequestConfig) => {
    if (url.endsWith('/summary')) return Promise.resolve({ data: SUMMARY });
    const kind = (config?.params as { kind?: string } | undefined)?.kind ?? '';
    return Promise.resolve({ data: lists[kind] ?? page([]) });
  });
}

function Location() {
  const location = useLocation();
  return <output aria-label="location">{location.pathname + location.search}</output>;
}

function renderTabs(entry = '/members/ada') {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>
        <Routes>
          <Route
            path="members/:handle"
            element={
              <>
                <MemberActivityTabs handle="ada" />
                <Location />
              </>
            }
          />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('MemberActivityTabs', () => {
  it('shows the summary line and the threads tab with a link to each thread when the member has threads', async () => {
    const get = mockApi({ THREADS: page([THREAD]) });

    renderTabs();

    expect(
      await screen.findByText('2 threads · 1 reply · 5 reactions received · 1 accepted answer'),
    ).toBeInTheDocument();
    const link = await screen.findByRole('link', { name: 'Which stop do you use' });
    expect(link).toHaveAttribute('href', '/forum/t/12/which-stop-do-you-use');
    expect(screen.getByText('I place my stop under the last swing low.')).toBeInTheDocument();
    expect(screen.getByText(/3 reactions/)).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/members/ada/activity', {
      params: { kind: 'THREADS', page: 0, size: 20 },
    });
  });

  it('links a reply to its anchor in the thread when the tab lists replies', async () => {
    mockApi({ REPLIES: page([REPLY]) });

    renderTabs('/members/ada?tab=replies');

    const link = await screen.findByRole('link', { name: 'Risk per trade' });
    expect(link).toHaveAttribute('href', '/forum/t/7/risk-per-trade#reply-4');
    expect(screen.getByText(/Reply #4 in/)).toBeInTheDocument();
  });

  it('shows the empty state of the tab when the list has no items', async () => {
    mockApi({});

    renderTabs('/members/ada?tab=accepted');

    expect(await screen.findByText('No accepted answers yet.')).toBeInTheDocument();
  });

  it('keeps the tab in the address and asks for its list when another tab is chosen', async () => {
    const get = mockApi({ THREADS: page([THREAD]), REACTED: page([REPLY]) });
    const user = userEvent.setup();
    renderTabs();
    await screen.findByRole('link', { name: 'Which stop do you use' });

    await user.click(screen.getByRole('tab', { name: 'Reactions received' }));

    expect(await screen.findByRole('link', { name: 'Risk per trade' })).toBeInTheDocument();
    expect(
      within(screen.getByRole('status', { name: 'location' })).getByText('/members/ada?tab=reactions'),
    ).toBeTruthy();
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/members/ada/activity', {
      params: { kind: 'REACTED', page: 0, size: 20 },
    });
  });

  it('asks for the page of the address when it names one', async () => {
    const get = mockApi({ THREADS: { ...page([THREAD], 25), page: 1 } });

    renderTabs('/members/ada?tab=threads&page=2');

    await screen.findByRole('link', { name: 'Which stop do you use' });
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/members/ada/activity', {
      params: { kind: 'THREADS', page: 1, size: 20 },
    });
    expect(screen.getByRole('listitem', { name: '2' })).toHaveClass('ant-pagination-item-active');
  });
});
