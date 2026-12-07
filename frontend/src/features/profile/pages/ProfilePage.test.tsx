import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { ProfilePage } from './ProfilePage';

const profile = {
  id: '0192-id',
  email: 'bob@example.com',
  emailVerified: true,
  handle: 'bob',
  displayName: 'Bob',
  bio: null,
  websiteUrl: null,
  timeZone: 'UTC',
  avatarUrl: null,
  roles: ['MEMBER'],
  trustLevel: 0,
  status: 'ACTIVE',
  handleChangeableAt: '2999-01-31T00:00:00Z',
  createdAt: '2026-01-01T00:00:00Z',
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <ProfilePage />
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('ProfilePage', () => {
  it('fills the form and names the date the handle can change again when the profile loads', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: profile });

    renderPage();

    expect(await screen.findByLabelText('Display name')).toHaveValue('Bob');
    expect(screen.getByLabelText('Handle')).toHaveValue('bob');
    expect(screen.getByText(/Handle can be changed again on 31 January 2999/)).toBeInTheDocument();
    expect(document.title).toBe('Profile · EdgeFromZero');
  });

  it('shows field messages and sends nothing when the bio is too long', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: profile });
    const patch = vi.spyOn(apiClient, 'patch');
    renderPage();
    const user = userEvent.setup();
    await user.click(await screen.findByLabelText('Bio'));
    await user.paste('a'.repeat(301));

    await user.click(screen.getByRole('button', { name: 'Save profile' }));

    expect(await screen.findByText('Use at most 300 characters.')).toBeInTheDocument();
    expect(patch).not.toHaveBeenCalled();
  });

  it('sends the form and shows the saved message when the values are valid', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: profile });
    const patch = vi.spyOn(apiClient, 'patch').mockResolvedValue({ data: { ...profile, displayName: 'Robert' } });
    renderPage();
    const user = userEvent.setup();
    const name = await screen.findByLabelText('Display name');
    await user.clear(name);
    await user.type(name, 'Robert');

    await user.click(screen.getByRole('button', { name: 'Save profile' }));

    await waitFor(() => expect(patch).toHaveBeenCalled());
    expect(patch.mock.calls[0]?.[1]).toMatchObject({ displayName: 'Robert', handle: 'bob', timeZone: 'UTC' });
    expect(await screen.findByText('Your profile is saved.')).toBeInTheDocument();
  });

  it('shows the server message when the handle is taken', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: profile });
    vi.spyOn(apiClient, 'patch').mockRejectedValue(
      new ApiError(409, 'HANDLE_TAKEN', 'That handle is already taken. Please choose another.'),
    );
    renderPage();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Save profile' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('That handle is already taken');
  });

  it('refuses a file that is not PNG or JPEG when one is chosen for the avatar', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: profile });
    const put = vi.spyOn(apiClient, 'put');
    renderPage();
    const input = await screen.findByLabelText('Choose a PNG or JPEG image');

    // userEvent honours the accept attribute, so the change event is fired directly
    const file = new File(['x'], 'a.gif', { type: 'image/gif' });
    await userEvent.setup({ applyAccept: false }).upload(input, file);

    expect(await screen.findByRole('alert')).toHaveTextContent('Choose a PNG or JPEG image.');
    expect(put).not.toHaveBeenCalled();
  });

  it('uploads the chosen image as multipart when Upload avatar is pressed', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: profile });
    const put = vi
      .spyOn(apiClient, 'put')
      .mockResolvedValue({ data: { avatarUrl: '/media/identity/avatars/2026/x.png' } });
    renderPage();
    const user = userEvent.setup();
    await user.upload(
      await screen.findByLabelText('Choose a PNG or JPEG image'),
      new File(['x'], 'a.png', { type: 'image/png' }),
    );

    await user.click(screen.getByRole('button', { name: 'Upload avatar' }));

    await waitFor(() => expect(put).toHaveBeenCalled());
    expect(put.mock.calls[0]?.[0]).toBe('/api/v1/me/avatar');
    expect((put.mock.calls[0]?.[1] as FormData).get('file')).toBeInstanceOf(File);
  });
});
