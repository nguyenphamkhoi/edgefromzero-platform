import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { Redirect, RedirectPage } from '../types';
import { RedirectsPage } from './RedirectsPage';

const admin = {
  id: 'u1',
  handle: 'ada',
  displayName: 'Ada',
  roles: ['ADMIN'],
  perms: ['REDIRECT_MANAGE'],
  mfa: true,
};

const hit: Redirect = {
  id: 'r1',
  fromPath: '/posts/old-risk/',
  toPath: '/posts/risk/',
  statusCode: 301,
  hits: 7,
  lastHitAt: '2026-12-10T08:00:00Z',
  createdAt: '2026-12-01T08:00:00Z',
};

const unused: Redirect = { ...hit, id: 'r2', fromPath: '/posts/older/', hits: 0, lastHitAt: null };

function page(items: Redirect[], total = items.length): { data: RedirectPage } {
  return { data: { items, page: 0, size: 25, total } };
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <RedirectsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  useAuthStore.setState({ user: admin });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('RedirectsPage', () => {
  it('lists the redirects with their hits and last hit when an Administrator opens it', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue(page([hit, unused]));

    renderPage();

    expect(await screen.findByText('/posts/old-risk/')).toBeInTheDocument();
    expect(screen.getByText('7')).toBeInTheDocument();
    expect(screen.getByText('Never')).toBeInTheDocument();
    expect(document.title).toBe('Redirects · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/admin/redirects', { params: { q: undefined, page: 0, size: 25 } });
  });

  it('shows a warning instead of the list when the member lacks REDIRECT_MANAGE', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['POST_WRITE'] } });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not manage redirects.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });

  it('searches both addresses from the first page when a search is entered', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue(page([hit]));
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('/posts/old-risk/');

    await user.type(screen.getByRole('searchbox', { name: 'Search redirects' }), ' risk {Enter}');

    await waitFor(() =>
      expect(get).toHaveBeenLastCalledWith('/api/v1/admin/redirects', { params: { q: 'risk', page: 0, size: 25 } }),
    );
  });

  it('creates a redirect with the trailing slash added when the form is valid', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([]));
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: hit });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('No redirects yet.');

    await user.click(screen.getByRole('button', { name: 'New redirect' }));
    const dialog = await screen.findByRole('dialog');
    const from = within(dialog).getByLabelText('Old address');
    await user.clear(from);
    await user.type(from, '/posts/old-risk');
    const to = within(dialog).getByLabelText('Redirects to');
    await user.clear(to);
    await user.type(to, '/posts/risk/');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/admin/redirects', {
        fromPath: '/posts/old-risk/',
        toPath: '/posts/risk/',
      }),
    );
  });

  it('refuses an address outside the site and sends nothing when the target is an absolute URL', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([]));
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('No redirects yet.');

    await user.click(screen.getByRole('button', { name: 'New redirect' }));
    const dialog = await screen.findByRole('dialog');
    const to = within(dialog).getByLabelText('Redirects to');
    await user.clear(to);
    await user.type(to, 'https://evil.example/');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    expect((await within(dialog).findAllByText('Enter a post address like /posts/my-post/.')).length).toBeGreaterThan(
      0,
    );
    expect(post).not.toHaveBeenCalled();
  });

  it("shows the server's REDIRECT_LOOP refusal in the dialog when a new target leads back", async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([hit]));
    const put = vi
      .spyOn(apiClient, 'put')
      .mockRejectedValue(new ApiError(409, 'REDIRECT_LOOP', errorMessage('REDIRECT_LOOP')));
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Change target of /posts/old-risk/' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Old address')).toBeDisabled();
    const to = within(dialog).getByLabelText('Redirects to');
    await user.clear(to);
    await user.type(to, '/posts/elsewhere/');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(errorMessage('REDIRECT_LOOP'));
    expect(put).toHaveBeenCalledWith('/api/v1/admin/redirects/r1', { toPath: '/posts/elsewhere/' });
  });

  it('deletes the redirect after the confirmation when Delete is confirmed', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([hit]));
    const remove = vi.spyOn(apiClient, 'delete').mockResolvedValue({ data: undefined });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Delete /posts/old-risk/' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/Delete the redirect from \/posts\/old-risk\//)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));

    await waitFor(() => expect(remove).toHaveBeenCalledWith('/api/v1/admin/redirects/r1'));
  });
});
