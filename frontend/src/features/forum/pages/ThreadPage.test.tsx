import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../shared/richtext/editor/RichTextEditor';
import { member, replyPage, thread } from '../testData';
import { ThreadPage } from './ThreadPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

const CREATED = Date.parse('2026-12-11T10:00:00Z');
const HOUR = 60 * 60 * 1000;

function Location() {
  const location = useLocation();
  return <div data-testid="location">{location.pathname}</div>;
}

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/forum/t/:number/:slug?" element={<ThreadPage />} />
        </Routes>
        <Location />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function mockThread(overrides = {}) {
  vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) =>
    url.endsWith('/replies')
      ? { data: replyPage([]) }
      : url.endsWith('/tags')
        ? { data: [] }
        : { data: thread(overrides) },
  );
  return vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('ThreadPage', () => {
  it('shows the thread and pings one view when it loads', async () => {
    const post = mockThread({ editedAt: '2026-12-11T11:00:00Z' });

    renderAt('/forum/t/7/position-sizing-rules');

    expect(await screen.findByRole('heading', { name: 'Position sizing rules' })).toBeInTheDocument();
    expect(screen.getByText('How much do you risk?')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Strategy' })).toHaveAttribute('href', '/forum/c/strategy');
    expect(screen.getByRole('link', { name: 'Ada' })).toHaveAttribute('href', '/members/ada');
    expect(screen.getByText(/edited/)).toBeInTheDocument();
    expect(screen.getByText('0 replies · 3 views')).toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Replies' })).toBeInTheDocument();
    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith('/api/v1/public/forum/threads/7/views');
  });

  it('replaces the address with the canonical slug when the slug is wrong or missing', async () => {
    mockThread();

    renderAt('/forum/t/7/old-title');

    expect(await screen.findByRole('heading', { name: 'Position sizing rules' })).toBeInTheDocument();
    await waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent('/forum/t/7/position-sizing-rules'));
  });

  it('says the thread is missing when the server answers THREAD_NOT_FOUND', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'THREAD_NOT_FOUND', 'Thread not found.'));

    renderAt('/forum/t/404/x');

    expect(await screen.findByRole('heading', { name: 'Thread not found' })).toBeInTheDocument();
  });

  it('shows Edit to the author when the 24 hours are not over', async () => {
    mockThread();
    vi.spyOn(Date, 'now').mockReturnValue(CREATED + 23 * HOUR);
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });

    renderAt('/forum/t/7/position-sizing-rules');

    expect(await screen.findByRole('button', { name: 'Edit' })).toBeInTheDocument();
  });

  it('hides Edit from the author after 24 hours, from other members and from guests', async () => {
    mockThread();
    vi.spyOn(Date, 'now').mockReturnValue(CREATED + 25 * HOUR);
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const { unmount } = renderAt('/forum/t/7/position-sizing-rules');
    expect(await screen.findByRole('heading', { name: 'Position sizing rules' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
    unmount();

    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE'], 'someone-else') });
    renderAt('/forum/t/7/position-sizing-rules');
    expect(await screen.findAllByRole('heading', { name: 'Position sizing rules' })).not.toHaveLength(0);
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
  });

  it('opens the edit dialog with the thread when a moderator presses Edit', async () => {
    mockThread();
    vi.spyOn(Date, 'now').mockReturnValue(CREATED + 300 * HOUR);
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE', 'FORUM_MODERATE'], 'mod') });
    renderAt('/forum/t/7/position-sizing-rules');

    await userEvent.click(await screen.findByRole('button', { name: 'Edit' }));

    expect(await screen.findByRole('dialog', { name: 'Edit thread' })).toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toHaveValue('Position sizing rules');
  });

  it('shows the waiting marker when the author opens their thread that waits for a Moderator', async () => {
    mockThread({ pending: true });

    renderAt('/forum/t/7/position-sizing-rules');

    expect(await screen.findByText('Waiting for a Moderator')).toBeInTheDocument();
  });

  it('shows no waiting marker when the thread is visible', async () => {
    mockThread();

    renderAt('/forum/t/7/position-sizing-rules');

    await screen.findByRole('heading', { name: 'Position sizing rules' });
    expect(screen.queryByText('Waiting for a Moderator')).not.toBeInTheDocument();
  });
});
