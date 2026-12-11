import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { PostView } from '../../posts/types';
import { ChangeAddressButton } from './ChangeAddressButton';

const admin = {
  id: 'u2',
  handle: 'root',
  displayName: 'Root',
  roles: ['ADMIN'],
  perms: ['POST_WRITE', 'REDIRECT_MANAGE'],
  mfa: true,
};

const published: PostView = {
  id: 'p1',
  slug: 'socket-resets',
  title: 'Socket resets',
  excerpt: 'How to test a breakout rule on ten years of gold prices without fooling yourself.',
  kind: 'article',
  errorText: null,
  bodyHtml: '<p>Body</p>',
  topics: [],
  status: 'PUBLISHED',
  coverKey: null,
  coverAlt: null,
  youtubeId: null,
  repoRef: null,
  author: null,
  slugFrozen: true,
  createdAt: '2026-12-10T10:00:00Z',
  updatedAt: '2026-12-11T10:00:00Z',
  version: 3,
};

function renderWith(view: PostView, onChanged = vi.fn()) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <ChangeAddressButton post={view} onChanged={onChanged} />
    </QueryClientProvider>,
  );
  return onChanged;
}

beforeEach(() => {
  useAuthStore.setState({ user: admin });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('ChangeAddressButton', () => {
  it('offers no change when the address still follows the title', () => {
    renderWith({ ...published, status: 'DRAFT', slugFrozen: false });

    expect(screen.queryByRole('button', { name: 'Change address' })).toBeNull();
  });

  it('offers no change when the member lacks REDIRECT_MANAGE', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['POST_WRITE'] } });

    renderWith(published);

    expect(screen.queryByRole('button', { name: 'Change address' })).toBeNull();
  });

  it('shows the old and new address and sends the new slug with the loaded version when confirmed', async () => {
    const saved = { ...published, slug: 'connection-resets', version: 4 };
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: saved });
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: saved });
    const user = userEvent.setup();
    const onChanged = renderWith(published);

    await user.click(screen.getByRole('button', { name: 'Change address' }));
    const dialog = await screen.findByRole('dialog');
    const input = within(dialog).getByLabelText('New slug');
    await user.clear(input);
    await user.type(input, 'connection-resets');
    expect(within(dialog).getByText('/posts/socket-resets/')).toBeInTheDocument();
    expect(within(dialog).getByText('/posts/connection-resets/')).toBeInTheDocument();
    expect(within(dialog).getByText(/A redirect from the old address/)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Change address' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/admin/posts/p1/slug', { newSlug: 'connection-resets', version: 3 }),
    );
    await waitFor(() => expect(onChanged).toHaveBeenCalledWith(saved));
  });

  it('refuses a slug with capitals and sends nothing when the new slug breaks the rule', async () => {
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderWith(published);

    await user.click(screen.getByRole('button', { name: 'Change address' }));
    const dialog = await screen.findByRole('dialog');
    const input = within(dialog).getByLabelText('New slug');
    await user.clear(input);
    await user.type(input, 'Bad Slug');
    await user.click(within(dialog).getByRole('button', { name: 'Change address' }));

    expect(
      await within(dialog).findByText('Use lowercase letters and digits, words joined by single dashes.'),
    ).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it("shows the server's REDIRECT_LOOP refusal when the post is changed back to an old address", async () => {
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(409, 'REDIRECT_LOOP', errorMessage('REDIRECT_LOOP')));
    const user = userEvent.setup();
    renderWith(published);

    await user.click(screen.getByRole('button', { name: 'Change address' }));
    const dialog = await screen.findByRole('dialog');
    const input = within(dialog).getByLabelText('New slug');
    await user.clear(input);
    await user.type(input, 'old-socket-resets');
    await user.click(within(dialog).getByRole('button', { name: 'Change address' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(errorMessage('REDIRECT_LOOP'));
  });
});
