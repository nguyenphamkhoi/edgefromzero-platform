import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { ReviewItemView } from '../types';
import { ReviewItemPage } from './ReviewItemPage';

const admin = {
  id: 'u2',
  handle: 'root',
  displayName: 'Root',
  roles: ['ADMIN'],
  perms: ['POST_WRITE', 'POST_SUBMIT', 'POST_PUBLISH'],
  mfa: true,
};

const post: ReviewItemView['post'] = {
  id: 'p1',
  title: 'Gold ranges in summer',
  excerpt: 'How to test a breakout rule on ten years of gold prices without fooling yourself.',
  kind: 'article',
  errorText: null,
  topics: [{ slug: 'risk', name: 'Risk' }],
  bodyHtml: '<p>Buy the breakout after the close.</p>',
  coverKey: null,
  coverAlt: null,
  youtubeId: null,
  repoRef: null,
  author: { id: 'u1', handle: 'ann', displayName: 'Ann' },
  revisionNumber: 3,
  submittedAt: '2026-12-11T08:00:00Z',
  version: 7,
};

const republished: ReviewItemView = {
  post,
  base: {
    revisionNumber: 2,
    title: 'Gold trends in summer',
    excerpt: post.excerpt,
    bodyHtml: '<p>Buy the breakout.</p>',
    createdAt: '2026-12-01T08:00:00Z',
  },
};

function mockReads(item: ReviewItemView | Error) {
  return vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    if (url === '/api/v1/me') return Promise.resolve({ data: { timeZone: 'Asia/Ho_Chi_Minh' } });
    return item instanceof Error ? Promise.reject(item) : Promise.resolve({ data: item });
  });
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const invalidate = vi.spyOn(queryClient, 'invalidateQueries');
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/admin/review/p1']}>
        <Routes>
          <Route path="/admin/review" element={<p>The queue</p>} />
          <Route path="/admin/review/:postId" element={<ReviewItemPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return { invalidate };
}

beforeEach(() => {
  useAuthStore.setState({ user: admin });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('ReviewItemPage', () => {
  it('marks the changed words against the last published revision when the post was published before', async () => {
    const get = mockReads(republished);

    renderPage();

    expect(await screen.findByRole('heading', { name: 'Gold ranges in summer' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/admin/review-queue/p1');
    expect(screen.getByText('trends', { selector: 'del' })).toBeInTheDocument();
    expect(screen.getByText('ranges', { selector: 'ins' })).toBeInTheDocument();
    // Words are split at whitespace only, so the full stop travels with its word.
    expect(screen.getByText('breakout.', { selector: 'del' })).toBeInTheDocument();
    expect(screen.getByText('breakout after the close.', { selector: 'ins' })).toBeInTheDocument();
    expect(screen.getByText(/Revision 2, last published/)).toBeInTheDocument();
    expect(screen.getByText('Ann')).toBeInTheDocument();
    expect(screen.getByText('Buy the breakout after the close.', { selector: 'p' })).toBeInTheDocument();
    for (const name of ['Approve now', 'Approve at…', 'Send back']) {
      expect(screen.getByRole('button', { name })).toBeInTheDocument();
    }
  });

  it('shows the whole post as new when it never was published', async () => {
    mockReads({ post, base: null });

    renderPage();

    expect(await screen.findByText('Never published: the whole post is new')).toBeInTheDocument();
    expect(screen.getByText('Gold ranges in summer', { selector: 'ins' })).toBeInTheDocument();
    expect(document.querySelectorAll('del')).toHaveLength(0);
  });

  it('approves now, refreshes the queue and returns to it when Approve now is pressed', async () => {
    mockReads(republished);
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { id: 'p1', status: 'PUBLISHED' } });
    const user = userEvent.setup();
    const { invalidate } = renderPage();

    await user.click(await screen.findByRole('button', { name: 'Approve now' }));

    expect(await screen.findByText('The queue')).toBeInTheDocument();
    expect(send).toHaveBeenCalledWith('/api/v1/posts/p1/approve', {});
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['admin', 'review'] });
  });

  it("schedules in the profile's time zone when Approve at… is used", async () => {
    mockReads(republished);
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { id: 'p1', status: 'SCHEDULED' } });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Approve at…' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText("In your profile's time zone (Asia/Ho_Chi_Minh).")).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Schedule' }));
    expect(await within(dialog).findByText('Choose when the post goes live.')).toBeInTheDocument();
    expect(send).not.toHaveBeenCalled();

    // Enter confirms the typed time and submits the dialog's form.
    await user.type(within(dialog).getByLabelText('Publish at'), '2030-01-02 10:00{enter}');

    expect(await screen.findByText('The queue')).toBeInTheDocument();
    expect(send).toHaveBeenCalledWith('/api/v1/posts/p1/approve', { publishAt: '2030-01-02T03:00:00.000Z' });
  });

  it('sends back with the review comment and returns to the queue when Send back is confirmed', async () => {
    mockReads(republished);
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { id: 'p1', status: 'DRAFT' } });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Send back' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Review comment'), 'Shorten the intro.');
    await user.click(within(dialog).getByRole('button', { name: 'Send back' }));

    expect(await screen.findByText('The queue')).toBeInTheDocument();
    expect(send).toHaveBeenCalledWith('/api/v1/posts/p1/send-back', { comment: 'Shorten the intro.' });
  });

  it('shows a message and reloads the queue when another administrator acted first', async () => {
    mockReads(republished);
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(409, 'POST_TRANSITION_INVALID', 'Moved on'));
    const user = userEvent.setup();
    const { invalidate } = renderPage();

    await user.click(await screen.findByRole('button', { name: 'Approve now' }));

    expect(await screen.findByText(/Another administrator acted on this post first/)).toBeInTheDocument();
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['admin', 'review', 'list'] });
    expect(screen.queryByRole('button', { name: 'Approve now' })).toBeNull();
  });

  it('says the post is no longer in review when the queue answers 404', async () => {
    mockReads(new ApiError(404, 'NOT_FOUND', 'Post not in review.'));

    renderPage();

    expect(await screen.findByText('This post is no longer in review.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to the review queue' })).toHaveAttribute('href', '/admin/review');
  });
});
