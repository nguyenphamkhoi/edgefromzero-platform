import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore, type AuthUser } from '../../../shared/auth/authStore';
import type { PublicPost } from '../types';
import { ReadMarker } from './ReadMarker';

const member: AuthUser = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: [], mfa: false };
const POST_ID = '0193b5a0-0000-7000-8000-00000000c014';
const post = { id: POST_ID, slug: 'ticks' } as PublicPost;

/** jsdom has no IntersectionObserver: this one lets the test say when the sentinel enters the viewport. */
class FakeObserver {
  static instances: FakeObserver[] = [];
  disconnected = false;
  constructor(private readonly callback: IntersectionObserverCallback) {
    FakeObserver.instances.push(this);
  }
  observe() {}
  disconnect() {
    this.disconnected = true;
  }
  enter() {
    if (this.disconnected) return;
    this.callback([{ isIntersecting: true } as IntersectionObserverEntry], this as unknown as IntersectionObserver);
  }
}

function enterAll() {
  act(() => FakeObserver.instances.forEach((observer) => observer.enter()));
}

let read = false;

function mockApi() {
  const get = vi.spyOn(apiClient, 'get').mockImplementation(async () => ({
    data: { items: [], page: 0, size: 1, total: read ? 1 : 0 },
  }));
  const put = vi.spyOn(apiClient, 'put').mockImplementation(async () => {
    read = true;
    return { status: 204 };
  });
  const del = vi.spyOn(apiClient, 'delete').mockImplementation(async () => {
    read = false;
    return { status: 204 };
  });
  return { get, put, del };
}

function renderMarker() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <ReadMarker post={post} />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  read = false;
  FakeObserver.instances = [];
  vi.stubGlobal('IntersectionObserver', FakeObserver);
});

afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  useAuthStore.setState({ user: null });
});

describe('ReadMarker', () => {
  it('marks the post read once when the end of the body is reached, however often it is seen', async () => {
    useAuthStore.setState({ user: member });
    const { get, put } = mockApi();

    renderMarker();
    const button = await screen.findByRole('button', { name: 'Mark as read' });
    await waitFor(() => expect(button).toBeEnabled());
    expect(button).toHaveAttribute('aria-pressed', 'false');
    expect(get).toHaveBeenCalledWith('/api/v1/me/reading-progress', { params: { postId: POST_ID, size: 1 } });

    enterAll();
    enterAll();

    expect(await screen.findByRole('button', { name: 'Mark as unread' })).toHaveAttribute('aria-pressed', 'true');
    expect(put).toHaveBeenCalledTimes(1);
    expect(put).toHaveBeenCalledWith(`/api/v1/me/reading-progress/${POST_ID}`);
    expect(screen.getByText('Read')).toBeInTheDocument();
  });

  it('marks the post unread by hand and the end of the body no longer marks it when the member pressed the button', async () => {
    read = true;
    useAuthStore.setState({ user: member });
    const { put, del } = mockApi();

    renderMarker();
    const button = await screen.findByRole('button', { name: 'Mark as unread' });
    await userEvent.click(button);

    expect(await screen.findByRole('button', { name: 'Mark as read' })).toHaveAttribute('aria-pressed', 'false');
    expect(del).toHaveBeenCalledWith(`/api/v1/me/reading-progress/${POST_ID}`);
    enterAll();
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(put).not.toHaveBeenCalled();
  });

  it('marks the post read by hand when the member presses the button', async () => {
    useAuthStore.setState({ user: member });
    const { put } = mockApi();

    renderMarker();
    const button = await screen.findByRole('button', { name: 'Mark as read' });
    await waitFor(() => expect(button).toBeEnabled());
    await userEvent.click(button);

    expect(await screen.findByRole('button', { name: 'Mark as unread' })).toBeInTheDocument();
    expect(put).toHaveBeenCalledTimes(1);
  });

  it('shows nothing, observes nothing and sends nothing when the visitor is a guest', async () => {
    const { get, put } = mockApi();

    const { container } = renderMarker();
    enterAll();
    await new Promise((resolve) => setTimeout(resolve, 20));

    expect(container).toBeEmptyDOMElement();
    expect(FakeObserver.instances).toHaveLength(0);
    expect(get).not.toHaveBeenCalled();
    expect(put).not.toHaveBeenCalled();
  });
});
