import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { AdminTag } from '../types';
import { TagsAdminPage } from './TagsAdminPage';

const moderator = {
  id: 'u1',
  handle: 'mo',
  displayName: 'Mo',
  roles: ['MODERATOR'],
  perms: ['FORUM_MODERATE'],
  mfa: true,
};

const risk: AdminTag = { id: 't1', slug: 'risk', name: 'Risk', threadCount: 4 };
const gold: AdminTag = { id: 't2', slug: 'gold', name: 'Gold', threadCount: 0 };

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <TagsAdminPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  useAuthStore.setState({ user: moderator });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('TagsAdminPage', () => {
  it('lists the tags with their slugs and thread counts when a moderator opens it', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [gold, risk] });

    renderPage();

    expect(await screen.findByText('Risk')).toBeInTheDocument();
    expect(screen.getByText('4')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Rename Gold' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Delete Risk' })).toBeInTheDocument();
    expect(document.title).toBe('Forum tags · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/tags');
  });

  it('shows a warning instead of the list when the member lacks FORUM_MODERATE', () => {
    useAuthStore.setState({ user: { ...moderator, perms: ['CATEGORY_MANAGE'] } });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not manage forum tags.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });

  it('shows the field error and sends nothing when the new name is too short', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'New tag' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Name'), 'R');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    expect(await within(dialog).findByText('Use at least 2 characters.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('creates the tag with the trimmed name and previews its address when the name is valid', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: risk });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'New tag' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Name'), ' Risk  Management ');
    expect(within(dialog).getByText(/\/forum\/tag\/risk-management/)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/admin/forum/tags', { name: 'Risk Management' }));
  });

  it("renames the tag and shows the server's slug clash inside the dialog when the new name is taken", async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [gold, risk] });
    const put = vi
      .spyOn(apiClient, 'put')
      .mockRejectedValue(new ApiError(409, 'TAG_SLUG_TAKEN', errorMessage('TAG_SLUG_TAKEN')));
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Rename Gold' }));
    const dialog = await screen.findByRole('dialog');
    const name = within(dialog).getByLabelText('Name');
    await user.clear(name);
    await user.type(name, 'risk');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(errorMessage('TAG_SLUG_TAKEN'));
    expect(put).toHaveBeenCalledWith('/api/v1/admin/forum/tags/t2', { name: 'risk' });
  });

  it('deletes the tag after the confirmation when the moderator confirms', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [gold, risk] });
    const remove = vi.spyOn(apiClient, 'delete').mockResolvedValue({ data: undefined });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Delete Risk' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/Delete the tag “Risk”/)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));

    await waitFor(() => expect(remove).toHaveBeenCalledWith('/api/v1/admin/forum/tags/t1'));
  });
});
