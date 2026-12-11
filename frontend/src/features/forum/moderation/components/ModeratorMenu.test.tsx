import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { news, strategy, thread } from '../../testData';
import type { ForumCategory, ThreadView } from '../../types';
import { ModeratorMenu } from './ModeratorMenu';

const blogDiscussions: ForumCategory = {
  ...strategy,
  id: 'c3',
  slug: 'blog-discussions',
  name: 'Blog discussions',
  system: true,
};

function renderMenu(view: ThreadView = thread()) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <ModeratorMenu thread={view} />
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('ModeratorMenu', () => {
  it('pins and locks the thread when a moderator presses the buttons', async () => {
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: thread() });
    renderMenu();
    const toolbar = screen.getByRole('toolbar', { name: 'Moderation' });

    expect(within(toolbar).queryByRole('button', { name: 'Unpin' })).not.toBeInTheDocument();
    await userEvent.click(within(toolbar).getByRole('button', { name: 'Pin everywhere' }));
    await userEvent.click(within(toolbar).getByRole('button', { name: 'Lock' }));

    await waitFor(() => expect(put).toHaveBeenCalledTimes(2));
    expect(put).toHaveBeenCalledWith('/api/v1/admin/forum/threads/7/pin', { scope: 'GLOBAL' });
    expect(put).toHaveBeenCalledWith('/api/v1/admin/forum/threads/7/lock', { locked: true });
  });

  it('offers Unpin, Unlock and Restore when the thread is pinned, locked and hidden', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: thread() });
    renderMenu(thread({ pinned: 'CATEGORY', locked: true, hidden: true }));

    expect(screen.getByRole('button', { name: 'Unpin' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Pin in category' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Unlock' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Hide…' })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Restore' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/admin/forum/threads/7/restore'));
  });

  it('shows the error message when the server refuses an action', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(409, 'NOT_HIDDEN', 'This is not hidden.'));
    renderMenu(thread({ hidden: true }));

    await userEvent.click(screen.getByRole('button', { name: 'Restore' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('This is not hidden.');
  });

  it('moves the thread to the chosen category when the move dialog is saved', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [strategy, news, blogDiscussions] });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: thread() });
    renderMenu();

    await userEvent.click(screen.getByRole('button', { name: 'Move…' }));
    const dialog = await screen.findByRole('dialog', { name: 'Move thread' });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Move' }));
    expect(await within(dialog).findByText('Choose a category.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();

    fireEvent.mouseDown(within(dialog).getByRole('combobox', { name: 'Category' }));
    expect(await screen.findAllByTitle('News')).not.toHaveLength(0);
    // The current Category and the system Category are not targets.
    expect(screen.queryByTitle('Strategy')).not.toBeInTheDocument();
    expect(screen.queryByTitle('Blog discussions')).not.toBeInTheDocument();
    fireEvent.click(screen.getAllByTitle('News').at(-1)!);
    await userEvent.click(within(dialog).getByRole('button', { name: 'Move' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/admin/forum/threads/7/category', { categoryId: 'c2' }),
    );
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Move thread' })).not.toBeInTheDocument());
  });

  it('hides the thread with the trimmed reason when the hide dialog is saved', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: thread({ hidden: true }) });
    renderMenu();

    await userEvent.click(screen.getByRole('button', { name: 'Hide…' }));
    const dialog = await screen.findByRole('dialog', { name: 'Hide thread' });
    const reason = within(dialog).getByLabelText('Reason (optional)');
    await userEvent.type(reason, ' x ');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Hide' }));
    expect(await within(dialog).findByText(/Use at least 3 characters/)).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();

    await userEvent.clear(reason);
    await userEvent.type(reason, '  Spam link  ');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Hide' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/admin/forum/threads/7/hide', { reason: 'Spam link' }),
    );
  });

  it('closes the hide dialog without a call when Escape is pressed', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderMenu();

    await userEvent.click(screen.getByRole('button', { name: 'Hide…' }));
    const reason = within(await screen.findByRole('dialog', { name: 'Hide thread' })).getByLabelText(
      'Reason (optional)',
    );
    await waitFor(() => expect(reason).toHaveFocus());
    await userEvent.keyboard('{Escape}');

    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Hide thread' })).not.toBeInTheDocument());
    expect(post).not.toHaveBeenCalled();
  });
});
