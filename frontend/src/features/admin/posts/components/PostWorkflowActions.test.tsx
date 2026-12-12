import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { PostView } from '../types';
import { PostWorkflowActions } from './PostWorkflowActions';

const author = {
  id: 'u1',
  handle: 'ann',
  displayName: 'Ann',
  roles: ['AUTHOR'],
  perms: ['POST_WRITE', 'POST_SUBMIT'],
  mfa: true,
};
const admin = {
  id: 'u2',
  handle: 'root',
  displayName: 'Root',
  roles: ['ADMIN'],
  perms: ['POST_WRITE', 'POST_SUBMIT', 'POST_PUBLISH'],
  mfa: true,
};

const post: PostView = {
  id: 'p1',
  slug: 'socket-resets',
  title: 'Socket resets',
  excerpt: 'How to test a breakout rule on ten years of gold prices without fooling yourself.',
  kind: 'article',
  errorText: null,
  bodyHtml: '<p>Body</p>',
  topics: [],
  status: 'DRAFT',
  coverKey: null,
  coverAlt: null,
  youtubeId: null,
  repoRef: null,
  author: null,
  slugFrozen: false,
  createdAt: '2026-12-10T10:00:00Z',
  updatedAt: '2026-12-11T10:00:00Z',
  version: 3,
};

function renderWith(view: PostView) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <PostWorkflowActions post={view} />
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('PostWorkflowActions', () => {
  it('submits a draft and hides the administrator buttons when the member is an author', async () => {
    useAuthStore.setState({ user: author });
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...post, status: 'IN_REVIEW' } });
    const user = userEvent.setup();
    renderWith(post);

    expect(screen.getByText('Draft')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Submit for review' }));

    await waitFor(() => expect(send).toHaveBeenCalledWith('/api/v1/posts/p1/submit'));
    expect(screen.queryByRole('button', { name: 'Unpublish' })).toBeNull();
  });

  it('blocks submit with a message when an image of the saved body has no alt text', () => {
    useAuthStore.setState({ user: author });
    renderWith({ ...post, bodyHtml: '<p>a</p><img src="/media/content/2026/a.png">' });

    expect(screen.getByRole('button', { name: 'Submit for review' })).toBeDisabled();
    expect(screen.getByText(/An image has no alt text/)).toBeInTheDocument();
  });

  it('shows no workflow button when an author looks at a post in review', () => {
    useAuthStore.setState({ user: author });
    renderWith({ ...post, status: 'IN_REVIEW' });

    expect(screen.getByText('In review')).toBeInTheDocument();
    expect(screen.queryByRole('button')).toBeNull();
  });

  it('approves now when an administrator presses the button', async () => {
    useAuthStore.setState({ user: admin });
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...post, status: 'PUBLISHED' } });
    const user = userEvent.setup();
    renderWith({ ...post, status: 'IN_REVIEW' });

    await user.click(screen.getByRole('button', { name: 'Approve now' }));

    await waitFor(() => expect(send).toHaveBeenCalledWith('/api/v1/posts/p1/approve', {}));
    expect(screen.getByRole('button', { name: 'Approve at…' })).toBeInTheDocument();
  });

  it('shows the transition message when the post moved on before the approval', async () => {
    useAuthStore.setState({ user: admin });
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'POST_TRANSITION_INVALID', errorMessage('POST_TRANSITION_INVALID')),
    );
    const user = userEvent.setup();
    renderWith({ ...post, status: 'IN_REVIEW' });

    await user.click(screen.getByRole('button', { name: 'Approve now' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('This post has moved on since you opened it.');
  });

  it('requires a comment and sends it back when the dialog is filled', async () => {
    useAuthStore.setState({ user: admin });
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...post, status: 'DRAFT' } });
    const user = userEvent.setup();
    renderWith({ ...post, status: 'SCHEDULED', scheduledAt: '2026-12-20T09:00:00Z' });

    expect(screen.getByText(/Scheduled for/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Send back' }));
    expect(await screen.findByRole('dialog')).toBeInTheDocument();
    await user.click(screen.getAllByRole('button', { name: 'Send back' }).at(-1)!);
    expect(await screen.findByText('Write what the author should change.')).toBeInTheDocument();
    expect(send).not.toHaveBeenCalled();

    await user.type(screen.getByLabelText('Review comment'), '  Tighten the intro.  ');
    await user.click(screen.getAllByRole('button', { name: 'Send back' }).at(-1)!);

    await waitFor(() =>
      expect(send).toHaveBeenCalledWith('/api/v1/posts/p1/send-back', { comment: 'Tighten the intro.' }),
    );
  });

  it('unpublishes only after the confirmation', async () => {
    useAuthStore.setState({ user: admin });
    const send = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...post, status: 'UNPUBLISHED' } });
    const user = userEvent.setup();
    renderWith({ ...post, status: 'PUBLISHED' });

    await user.click(screen.getByRole('button', { name: 'Unpublish' }));
    expect(await screen.findByText(/The post leaves the blog at once/)).toBeInTheDocument();
    expect(send).not.toHaveBeenCalled();
    await user.click(screen.getAllByRole('button', { name: 'Unpublish' }).at(-1)!);

    await waitFor(() => expect(send).toHaveBeenCalledWith('/api/v1/posts/p1/unpublish'));
  });
});
