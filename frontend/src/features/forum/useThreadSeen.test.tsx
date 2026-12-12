import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, render, renderHook, screen, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../shared/api/client';
import { useAuthStore } from '../../shared/auth/authStore';
import { ThreadPage } from './pages/ThreadPage';
import { member, reply, replyPage, thread } from './testData';
import { useThreadSeen } from './useThreadSeen';

/** jsdom has no IntersectionObserver: this one reports its targets as visible when the test says so. */
class FakeObserver {
  static instances: FakeObserver[] = [];
  readonly root = null;
  readonly rootMargin = '';
  readonly thresholds = [];
  private targets: Element[] = [];

  constructor(private readonly callback: IntersectionObserverCallback) {
    FakeObserver.instances.push(this);
  }

  observe(target: Element) {
    this.targets.push(target);
  }

  unobserve() {}

  disconnect() {
    this.targets = [];
  }

  takeRecords() {
    return [];
  }

  enter() {
    if (this.targets.length === 0) return;
    const entries = this.targets.map((target) => ({ isIntersecting: true, target }) as IntersectionObserverEntry);
    this.callback(entries, this as unknown as IntersectionObserver);
  }
}

let visibility: DocumentVisibilityState = 'visible';

function setVisibility(next: DocumentVisibilityState) {
  visibility = next;
  document.dispatchEvent(new Event('visibilitychange'));
}

function enterAll() {
  act(() => FakeObserver.instances.forEach((observer) => observer.enter()));
}

/** Moves the clock, then lets a ping started by a timer reach `apiClient.post` (the mutation awaits before it). */
async function flush(ms = 0) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms);
    await vi.advanceTimersByTimeAsync(0);
  });
}

const SEEN_URL = '/api/v1/forum/threads/7/seen';

function seenCalls(post: { mock: { calls: unknown[][] } }) {
  return post.mock.calls.filter(([url]) => url === SEEN_URL);
}

function renderSeen(lastReadNumber: number | null) {
  const queryClient = new QueryClient();
  const invalidate = vi.spyOn(queryClient, 'invalidateQueries');
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  );
  const target = document.createElement('div');
  renderHook(() => useThreadSeen(7, lastReadNumber, target), { wrapper });
  return invalidate;
}

beforeEach(() => {
  FakeObserver.instances = [];
  visibility = 'visible';
  vi.stubGlobal('IntersectionObserver', FakeObserver);
  Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => visibility });
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  Reflect.deleteProperty(document, 'visibilityState');
  useAuthStore.setState({ user: null });
});

describe('useThreadSeen', () => {
  it('pings once the last reply is visible and again every 60 seconds when the tab stays visible', async () => {
    vi.useFakeTimers();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
    const invalidate = renderSeen(40);

    await flush(5_000);
    expect(seenCalls(post)).toHaveLength(0);

    enterAll();
    await flush();
    expect(seenCalls(post)).toEqual([[SEEN_URL, { lastReadNumber: 40 }]]);
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['forum', 'threads', 'list'] });

    await flush(59_999);
    expect(seenCalls(post)).toHaveLength(1);
    await flush(1);
    expect(seenCalls(post)).toHaveLength(2);
    await flush(60_000);
    expect(seenCalls(post)).toHaveLength(3);
  });

  it('sends no ping when the tab is hidden and starts once it is visible again', async () => {
    vi.useFakeTimers();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
    visibility = 'hidden';
    renderSeen(12);

    enterAll();
    await flush(180_000);
    expect(seenCalls(post)).toHaveLength(0);

    act(() => setVisibility('visible'));
    await flush();
    expect(seenCalls(post)).toEqual([[SEEN_URL, { lastReadNumber: 12 }]]);

    act(() => setVisibility('hidden'));
    await flush(180_000);
    expect(seenCalls(post)).toHaveLength(1);
  });

  it('observes nothing and sends no ping when there is no position to send (a guest)', async () => {
    vi.useFakeTimers();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
    renderSeen(null);

    await flush(120_000);
    expect(FakeObserver.instances).toHaveLength(0);
    expect(post).not.toHaveBeenCalled();
  });
});

describe('ThreadPage read tracking', () => {
  function renderThread(firstUnread: { number: number; page: number } | null) {
    vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) =>
      url.endsWith('/replies')
        ? { data: replyPage([reply(21), reply(22), reply(25)], 25, 1) }
        : { data: thread({ replyCount: 25, firstUnread }) },
    );
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={['/forum/t/7/position-sizing-rules?page=2']}>
          <Routes>
            <Route path="/forum/t/:number/:slug?" element={<ThreadPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );
    return post;
  }

  it('links the header to the first unread reply and pings the highest number shown when a member reads', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const post = renderThread({ number: 22, page: 1 });

    expect(await screen.findByRole('link', { name: 'Jump to first unread' })).toHaveAttribute(
      'href',
      '/forum/t/7/position-sizing-rules?page=2#reply-22',
    );
    expect(await screen.findByRole('article', { name: 'Reply #25' })).toBeInTheDocument();
    await waitFor(() => expect(FakeObserver.instances.length).toBeGreaterThan(0));
    expect(seenCalls(post)).toHaveLength(0);

    enterAll();

    await waitFor(() => expect(seenCalls(post)).toEqual([[SEEN_URL, { lastReadNumber: 25 }]]));
  });

  it('shows no jump link and sends no seen ping when a guest reads', async () => {
    const post = renderThread(null);

    expect(await screen.findByRole('article', { name: 'Reply #25' })).toBeInTheDocument();
    enterAll();

    expect(FakeObserver.instances).toHaveLength(0);
    expect(screen.queryByRole('link', { name: 'Jump to first unread' })).not.toBeInTheDocument();
    expect(seenCalls(post)).toHaveLength(0);
  });
});
