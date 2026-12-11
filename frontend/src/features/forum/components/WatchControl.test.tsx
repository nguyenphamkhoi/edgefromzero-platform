import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { WatchTarget } from '../api';
import { member } from '../testData';
import { WatchControl } from './WatchControl';

function renderControl(target: WatchTarget) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <WatchControl {...target} />
    </QueryClientProvider>,
  );
}

async function choose(selectName: string, optionLabel: string) {
  fireEvent.mouseDown(await screen.findByRole('combobox', { name: selectName }));
  const options = await screen.findAllByTitle(optionLabel);
  const option = options.at(-1);
  if (!option) throw new Error(`No option ${optionLabel}`);
  fireEvent.click(option);
}

/** A promise the test settles, so the optimistic level can be seen while the save is in flight. */
function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

function selectedText(): string {
  return document.querySelector('.ant-select-content')?.getAttribute('title') ?? '';
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('WatchControl', () => {
  it('shows nothing and asks nothing when the visitor may not take part in the forum', () => {
    const get = vi.spyOn(apiClient, 'get');
    useAuthStore.setState({ user: member([]) });

    renderControl({ thread: 7 });

    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });

  it('shows the inherited level with its note when the thread has no level of its own', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { level: 'WATCHING', inherited: true } });

    renderControl({ thread: 7 });

    expect(await screen.findByText(/Inherits from the category\./)).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Notifications for this thread' })).toBeInTheDocument();
    expect(selectedText()).toBe('Watching');
    expect(screen.queryByRole('button', { name: 'Use the category level' })).not.toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/forum/threads/7/subscription');
  });

  it('shows the new level at once and saves it when a level is chosen', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { level: 'NORMAL', inherited: true } });
    const pending = deferred<{ data: unknown }>();
    const put = vi.spyOn(apiClient, 'put').mockReturnValue(pending.promise);
    renderControl({ category: 'strategy' });
    await screen.findByText(/The default level\./);

    await choose('Notifications for this category', 'Muted');

    await waitFor(() => expect(selectedText()).toBe('Muted'));
    expect(put).toHaveBeenCalledWith('/api/v1/forum/categories/strategy/subscription', { level: 'MUTED' });
    pending.resolve({ data: { level: 'MUTED', inherited: false } });
    expect(await screen.findByRole('button', { name: 'Use the default' })).toBeInTheDocument();
  });

  it('goes back to the previous level and says why when the save fails', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { level: 'NORMAL', inherited: true } });
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(404, 'THREAD_NOT_FOUND', 'x'));
    renderControl({ thread: 7 });
    await screen.findByText(/Inherits from the category\./);

    await choose('Notifications for this thread', 'Watching');

    expect(await screen.findByRole('alert')).toHaveTextContent('That thread does not exist or is no longer available.');
    await waitFor(() => expect(selectedText()).toBe('Normal'));
  });

  it('clears the thread level so it inherits again when the reset is pressed', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const get = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValueOnce({ data: { level: 'MUTED', inherited: false } })
      .mockResolvedValue({ data: { level: 'WATCHING', inherited: true } });
    const del = vi.spyOn(apiClient, 'delete').mockResolvedValue({ data: undefined });
    renderControl({ thread: 7 });

    fireEvent.click(await screen.findByRole('button', { name: 'Use the category level' }));

    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/v1/forum/threads/7/subscription'));
    expect(await screen.findByText(/Inherits from the category\./)).toBeInTheDocument();
    expect(get).toHaveBeenCalledTimes(2);
  });
});
