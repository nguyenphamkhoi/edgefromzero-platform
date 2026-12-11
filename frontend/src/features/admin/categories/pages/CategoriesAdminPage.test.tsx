import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { AdminCategory } from '../types';
import { CategoriesAdminPage } from './CategoriesAdminPage';

const admin = {
  id: 'u1',
  handle: 'ada',
  displayName: 'Ada',
  roles: ['ADMIN'],
  perms: ['CATEGORY_MANAGE'],
  mfa: true,
};

const system: AdminCategory = {
  id: 'c1',
  slug: 'blog-discussions',
  name: 'Blog discussions',
  description: 'Posts',
  colour: '#2563eb',
  whoCanStart: 'STAFF',
  qaMode: false,
  system: true,
  threadCount: 0,
  position: 0,
  version: 3,
};

const questions: AdminCategory = {
  ...system,
  id: 'c2',
  slug: 'questions',
  name: 'Questions',
  description: null,
  whoCanStart: 'EVERYONE',
  qaMode: true,
  system: false,
  position: 10,
  version: 0,
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <CategoriesAdminPage />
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

describe('CategoriesAdminPage', () => {
  it('lists the categories and offers no delete button on the system row when an Administrator opens it', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [system, questions] });

    renderPage();

    expect(await screen.findByText('Blog discussions')).toBeInTheDocument();
    expect(screen.getByText('System')).toBeInTheDocument();
    expect(screen.getByText('Staff only')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Edit Blog discussions' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete Blog discussions' })).toBeNull();
    expect(screen.getByRole('button', { name: 'Delete Questions' })).toBeInTheDocument();
    expect(document.title).toBe('Forum categories · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/admin/forum/categories');
  });

  it('shows a warning instead of the list when the member lacks CATEGORY_MANAGE', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['USER_MANAGE'] } });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not manage forum categories.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });

  it('shows the field errors and sends nothing when the new category breaks the rules', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [system] });
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('Blog discussions');

    await user.click(screen.getByRole('button', { name: 'New category' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Name'), 'S');
    await user.type(within(dialog).getByLabelText('Slug'), 'Bad Slug');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    expect(await within(dialog).findByText('Use at least 2 characters.')).toBeInTheDocument();
    expect(
      within(dialog).getByText('Use lowercase letters and digits, words joined by single dashes.'),
    ).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('creates the category with a lower-case colour and no blank description when the form is valid', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [system] });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: questions });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('Blog discussions');

    await user.click(screen.getByRole('button', { name: 'New category' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Name'), 'Questions');
    await user.type(within(dialog).getByLabelText('Slug'), 'questions');
    await user.click(within(dialog).getByRole('switch'));
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/admin/forum/categories', {
        name: 'Questions',
        slug: 'questions',
        description: null,
        position: 0,
        colour: '#2563eb',
        whoCanStart: 'EVERYONE',
        qaMode: true,
      }),
    );
  });

  it('edits without the slug, with the loaded version, and locks the rules of a system category', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [system] });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: system });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Edit Blog discussions' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Slug')).toBeDisabled();
    expect(within(dialog).getByRole('switch')).toBeDisabled();
    const name = within(dialog).getByLabelText('Name');
    await user.clear(name);
    await user.type(name, 'Post talk');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/admin/forum/categories/c1', {
        name: 'Post talk',
        description: 'Posts',
        position: 0,
        colour: '#2563eb',
        whoCanStart: 'STAFF',
        qaMode: false,
        version: 3,
      }),
    );
  });

  it("shows the server's refusal inside the delete confirmation when the delete fails", async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [system, questions] });
    const remove = vi
      .spyOn(apiClient, 'delete')
      .mockRejectedValue(new ApiError(409, 'CATEGORY_SYSTEM_PROTECTED', errorMessage('CATEGORY_SYSTEM_PROTECTED')));
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Delete Questions' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/Delete the category “Questions”/)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent('This is a system category');
    expect(remove).toHaveBeenCalledWith('/api/v1/admin/forum/categories/c2');
  });
});
