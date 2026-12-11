import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { listItem, news, strategy, tag } from '../testData';
import { CategoryPage } from './CategoryPage';
import { TagThreadsPage } from './TagThreadsPage';

const TAGS = [tag('risk', 'Risk', 1), tag('xauusd', 'XAUUSD', 0)];

function Location() {
  const location = useLocation();
  return <div data-testid="location">{location.pathname + location.search}</div>;
}

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/forum/c/:slug" element={<CategoryPage />} />
          <Route path="/forum/tag/:slug" element={<TagThreadsPage />} />
        </Routes>
        <Location />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function mockApi() {
  return vi.spyOn(apiClient, 'get').mockImplementation(async (url, config) => {
    if (url === '/api/v1/public/forum/categories') return { data: [strategy, news] };
    if (url === '/api/v1/public/forum/tags') return { data: TAGS };
    const query = config?.params as { tag?: string; sort?: string } | undefined;
    if (query?.tag === 'gone') throw new ApiError(404, 'TAG_NOT_FOUND', errorMessage('TAG_NOT_FOUND'));
    const item = {
      ...listItem(1, query?.tag ? 'A tagged thread' : 'Any thread'),
      tags: [{ slug: 'risk', name: 'Risk' }],
    };
    return { data: { items: [item], page: 0, size: 20, total: 1 } };
  });
}

afterEach(() => vi.restoreAllMocks());

describe('TagThreadsPage', () => {
  it('lists the threads of every category with the tag and switches the sort when a tab is chosen', async () => {
    const get = mockApi();

    renderAt('/forum/tag/risk');

    expect(await screen.findByRole('link', { name: 'A tagged thread' })).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'Tag: Risk' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/threads', {
      params: { tag: 'risk', sort: 'latest', page: 0, size: 20 },
    });
    await userEvent.click(screen.getByRole('tab', { name: 'Unanswered' }));

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('/api/v1/public/forum/threads', {
        params: { tag: 'risk', sort: 'unanswered', page: 0, size: 20 },
      }),
    );
    expect(screen.getByTestId('location')).toHaveTextContent('/forum/tag/risk?sort=unanswered');
  });

  it('says the tag is missing when the list answers TAG_NOT_FOUND', async () => {
    mockApi();

    renderAt('/forum/tag/gone');

    expect(await screen.findByRole('heading', { name: 'Tag not found' })).toBeInTheDocument();
  });
});

describe('CategoryPage tag filter', () => {
  it('keeps the chosen tag in the address and filters the list by it when a tag is picked', async () => {
    const get = mockApi();
    renderAt('/forum/c/strategy?sort=unanswered');
    expect(await screen.findByRole('link', { name: 'Any thread' })).toBeInTheDocument();

    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Filter by tag' }));
    const option = (await screen.findAllByTitle('Risk')).at(-1);
    if (!option) throw new Error('No option Risk');
    fireEvent.click(option);

    expect(await screen.findByRole('link', { name: 'A tagged thread' })).toBeInTheDocument();
    expect(screen.getByTestId('location')).toHaveTextContent('/forum/c/strategy?tag=risk&sort=unanswered');
    expect(get).toHaveBeenCalledWith('/api/v1/public/forum/threads', {
      params: { category: 'strategy', tag: 'risk', sort: 'unanswered', page: 0, size: 20 },
    });
  });

  it('links the tag chips of a row to the tag page when a thread carries tags', async () => {
    mockApi();
    renderAt('/forum/c/strategy');

    const chip = await screen.findByRole('link', { name: 'Risk' });

    expect(chip).toHaveAttribute('href', '/forum/tag/risk');
  });
});
