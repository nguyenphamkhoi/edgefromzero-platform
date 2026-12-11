import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import { listItem, member, news, strategy } from '../testData';
import { CategoryPage } from './CategoryPage';

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/forum/c/:slug" element={<CategoryPage />} />
          <Route path="/forum/new" element={<div>composer</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function mockApi() {
  return vi.spyOn(apiClient, 'get').mockImplementation(async (url, config) => {
    if (url === '/api/v1/public/forum/categories') return { data: [strategy, news] };
    if (url === '/api/v1/public/forum/tags') return { data: [] };
    const sort = (config?.params as { sort?: string } | undefined)?.sort;
    const items = sort === 'unanswered' ? [listItem(2, 'An unanswered question')] : [listItem(1, 'A latest thread')];
    return { data: { items, page: 0, size: 20, total: items.length } };
  });
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('CategoryPage', () => {
  it('lists the latest threads and switches to unanswered when the tab is chosen', async () => {
    const get = mockApi();

    renderAt('/forum/c/strategy');

    expect(await screen.findByRole('link', { name: 'A latest thread' })).toHaveAttribute(
      'href',
      '/forum/t/1/a-latest-thread',
    );
    expect(screen.getByRole('heading', { name: 'Strategy' })).toBeInTheDocument();
    expect(screen.getByText('1 reply · 5 views')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('tab', { name: 'Unanswered' }));

    expect(await screen.findByRole('link', { name: 'An unanswered question' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/threads', {
      params: { category: 'strategy', sort: 'unanswered', page: 0, size: 20 },
    });
  });

  it('requests the top threads of the week, then of the chosen period, when the Top tab is chosen', async () => {
    const get = mockApi();

    renderAt('/forum/c/strategy');
    await screen.findByRole('link', { name: 'A latest thread' });
    expect(screen.queryByRole('combobox', { name: 'Period' })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('tab', { name: 'Top' }));

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('/api/v1/public/forum/threads', {
        params: { category: 'strategy', sort: 'top', period: 'week', page: 0, size: 20 },
      }),
    );
    await userEvent.click(screen.getByRole('combobox', { name: 'Period' }));
    await userEvent.click(await screen.findByText('All time'));

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('/api/v1/public/forum/threads', {
        params: { category: 'strategy', sort: 'top', period: 'all', page: 0, size: 20 },
      }),
    );
  });

  it('reads the Top tab and its period from the address', async () => {
    const get = mockApi();

    renderAt('/forum/c/strategy?sort=top&period=month');

    expect(await screen.findByRole('tab', { name: 'Top', selected: true })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/threads', {
      params: { category: 'strategy', sort: 'top', period: 'month', page: 0, size: 20 },
    });
  });

  it('shows New thread to a member who may write when the category is open to everyone', async () => {
    mockApi();
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });

    renderAt('/forum/c/strategy');

    await userEvent.click(await screen.findByRole('button', { name: 'New thread' }));

    expect(await screen.findByText('composer')).toBeInTheDocument();
  });

  it('hides New thread from guests and from members when the category is staff-only', async () => {
    mockApi();

    const { unmount } = renderAt('/forum/c/strategy');
    expect(await screen.findByRole('link', { name: 'A latest thread' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New thread' })).not.toBeInTheDocument();
    unmount();

    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderAt('/forum/c/news');
    expect(await screen.findByRole('heading', { name: 'News' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New thread' })).not.toBeInTheDocument();
  });

  it('says the category is missing when the list answers CATEGORY_NOT_FOUND', async () => {
    vi.spyOn(apiClient, 'get').mockImplementation(async (url) => {
      if (url === '/api/v1/public/forum/categories') return { data: [] };
      throw new ApiError(404, 'CATEGORY_NOT_FOUND', 'That forum category no longer exists.');
    });

    renderAt('/forum/c/gone');

    await waitFor(() => expect(screen.getByRole('heading', { name: 'Category not found' })).toBeInTheDocument());
  });
});
