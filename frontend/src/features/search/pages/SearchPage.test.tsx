import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { TITLE_SUFFIX } from '../../../shared/hooks/usePageTitle';
import { news, strategy, tag } from '../../forum/testData';
import type { SearchPostHit, SearchThreadHit, SiteSearchResult } from '../types';
import { SearchPage } from './SearchPage';

const EXCERPT = 'An excerpt that is long enough to pass the fifty character rule.';

function postHit(slug: string, displayTitle: string, kind: SearchPostHit['kind'] = 'article'): SearchPostHit {
  return {
    slug,
    displayTitle,
    kind,
    excerpt: EXCERPT,
    publishedAt: '2026-12-01T10:00:00Z',
    snippet: [
      { text: 'We ', match: false },
      { text: 'read', match: true },
      { text: ' the <script>alert(1)</script> manual.', match: false },
    ],
  };
}

function threadHit(number: number, title: string, solved = false, tags: SearchThreadHit['tags'] = []): SearchThreadHit {
  return {
    number,
    slug: 'sizing-question',
    title,
    categorySlug: 'trading',
    categoryName: 'Trading',
    replyCount: 3,
    solved,
    lastReplyAt: '2026-12-02T10:00:00Z',
    snippet: [
      { text: 'How do you ', match: false },
      { text: 'size', match: true },
      { text: ' a position?', match: false },
    ],
    tags,
  };
}

function result(posts: SearchPostHit[], postTotal: number, threads: SearchThreadHit[], threadTotal: number) {
  const data: SiteSearchResult = {
    q: 'read',
    posts: { items: posts, total: postTotal },
    threads: { items: threads, total: threadTotal },
  };
  return { data };
}

type SearchParams = { q: string; scope: string; page: number; size: number } & Record<string, unknown>;

/**
 * Answers the forum filter lists (FRM-01 Categories, FRM-02 Tags) and every search with `answer`, so the forum tab's
 * filter bar has its options.
 */
function mockApi(answer: (params: SearchParams) => { data: SiteSearchResult } | Promise<never>) {
  return vi.spyOn(apiClient, 'get').mockImplementation((url, config) => {
    if (url === '/api/v1/public/forum/categories') return Promise.resolve({ data: [strategy, news] });
    if (url === '/api/v1/public/forum/tags') return Promise.resolve({ data: [tag('risk', 'Risk')] });
    return Promise.resolve(answer((config as { params: SearchParams }).params));
  });
}

async function choose(selectName: string, optionLabel: string) {
  fireEvent.mouseDown(screen.getByRole('combobox', { name: selectName }));
  const options = await screen.findAllByTitle(optionLabel);
  const option = options.at(-1);
  if (!option) throw new Error(`No option ${optionLabel}`);
  fireEvent.click(option);
}

function Location() {
  const location = useLocation();
  return <output data-testid="location">{location.pathname + location.search}</output>;
}

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route
            path="search"
            element={
              <>
                <SearchPage />
                <Location />
              </>
            }
          />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('SearchPage', () => {
  it('shows both counts and the post hits with highlights when the query matches', async () => {
    const get = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValue(
        result([postHit('reading', 'Reading the manual'), postHit('ticks', "KeyError: 'close'", 'gotcha')], 2, [], 7),
      );

    const { container } = renderAt('/search?q=%20read%20');

    expect(await screen.findByRole('link', { name: 'Reading the manual' })).toHaveAttribute('href', '/posts/reading/');
    expect(get).toHaveBeenCalledWith('/api/v1/public/search', {
      params: { q: 'read', scope: 'all', page: 0, size: 20 },
    });
    expect(document.title).toBe('Search' + TITLE_SUFFIX);
    expect(screen.getByRole('tab', { name: 'Posts (2)' })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByRole('tab', { name: 'Forum (7)' })).toHaveAttribute('aria-selected', 'false');
    const gotcha = screen.getByRole('link', { name: "KeyError: 'close'" });
    expect(gotcha.querySelector('code')).toHaveTextContent("KeyError: 'close'");
    const marks = container.querySelectorAll('mark');
    expect(marks).toHaveLength(2);
    expect(marks[0]).toHaveTextContent('read');
    expect(container.querySelector('script')).toBeNull();
    expect(screen.getAllByText(/the <script>alert\(1\)<\/script> manual\./)).toHaveLength(2);
    expect(screen.getByRole('searchbox', { name: 'Search posts and the forum' })).toHaveValue('read');
  });

  it('shows the thread hits and keeps the tab in the address when the forum tab is chosen', async () => {
    mockApi(() =>
      result(
        [postHit('reading', 'Reading the manual')],
        1,
        [threadHit(42, 'Sizing a position', true, [{ slug: 'risk', name: 'Risk' }])],
        1,
      ),
    );
    const user = userEvent.setup();
    renderAt('/search?q=size');

    await user.click(await screen.findByRole('tab', { name: 'Forum (1)' }));

    const link = await screen.findByRole('link', { name: 'Sizing a position' });
    expect(link).toHaveAttribute('href', '/forum/t/42/sizing-question');
    const hits = within(screen.getByRole('tabpanel')).getByRole('list');
    expect(within(hits).getByText('Trading')).toBeInTheDocument();
    expect(within(hits).getByText('3 replies')).toBeInTheDocument();
    expect(within(hits).getByText('Solved')).toBeInTheDocument();
    expect(within(hits).getByRole('link', { name: 'Risk' })).toHaveAttribute('href', '/forum/tag/risk');
    expect(within(hits).getByText('size').tagName).toBe('MARK');
    expect(screen.getByTestId('location')).toHaveTextContent('/search?q=size&tab=forum');
  });

  it('moves to the forum tab when the right arrow key is pressed on the tabs', async () => {
    mockApi(() => result([postHit('reading', 'Reading')], 1, [threadHit(9, 'A thread')], 1));
    const user = userEvent.setup();
    renderAt('/search?q=read');

    const posts = await screen.findByRole('tab', { name: 'Posts (1)' });
    posts.focus();
    await user.keyboard('{ArrowRight}{Enter}');

    await waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent('/search?q=read&tab=forum'));
    expect(await screen.findByRole('link', { name: 'A thread' })).toBeInTheDocument();
  });

  it('asks the tab scope for its page when a later page is opened', async () => {
    const get = mockApi((params) =>
      params.scope === 'all'
        ? result([], 0, [threadHit(1, 'First page thread')], 45)
        : { data: { q: 'size', threads: { items: [threadHit(2, 'Third page thread')], total: 45 } } },
    );

    renderAt('/search?q=size&tab=forum&page=3');

    expect(await screen.findByRole('link', { name: 'Third page thread' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/search', {
      params: { q: 'size', scope: 'forum', page: 2, size: 20 },
    });
    expect(screen.getByRole('tab', { name: 'Forum (45)' })).toBeInTheDocument();
    expect(screen.getByTitle('3')).toBeInTheDocument();
  });

  it('puts the query into the address and drops the page when the form is sent', async () => {
    mockApi(() => result([], 0, [], 0));
    const user = userEvent.setup();
    renderAt('/search?q=old&tab=forum&page=2');

    const box = screen.getByRole('searchbox', { name: 'Search posts and the forum' });
    await user.clear(box);
    await user.type(box, '  position sizing {Enter}');

    await waitFor(() =>
      expect(screen.getByTestId('location')).toHaveTextContent('/search?q=position+sizing&tab=forum'),
    );
  });

  it('shows no results when nothing matches', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(result([], 0, [], 0));

    renderAt('/search?q=nothing');

    expect(await screen.findByText('No results')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Posts (0)' })).toBeInTheDocument();
  });

  it('asks for two characters and sends no request when the query is too short', async () => {
    const get = vi.spyOn(apiClient, 'get');
    const user = userEvent.setup();
    renderAt('/search?q=a');

    expect(screen.getByText('Type at least 2 characters to search.')).toBeInTheDocument();
    expect(screen.queryByRole('tablist')).toBeNull();

    const box = screen.getByRole('searchbox', { name: 'Search posts and the forum' });
    fireEvent.change(box, { target: { value: ' b ' } });
    await user.click(screen.getByRole('button', { name: 'Search' }));

    expect(await screen.findByText('Type at least 2 characters.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
    expect(screen.getByTestId('location')).toHaveTextContent('/search?q=a');
  });

  it('shows the error when the search fails', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new Error('offline'));

    renderAt('/search?q=read');

    expect(await screen.findByRole('alert')).toBeInTheDocument();
  });

  it('reads the filters from the address and sends them with the forum section when the forum tab shows', async () => {
    const get = mockApi(() => result([], 0, [threadHit(5, 'Filtered thread', true)], 1));

    renderAt('/search?q=size&tab=forum&category=strategy&tag=risk&solved=first');

    expect(await screen.findByRole('link', { name: 'Filtered thread' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/search', {
      params: { q: 'size', scope: 'all', page: 0, size: 20, category: 'strategy', tag: 'risk', solved: 'first' },
    });
    const filters = screen.getByRole('group', { name: 'Forum filters' });
    expect(within(filters).getByRole('combobox', { name: 'Category' })).toBeInTheDocument();
    expect(within(filters).getByRole('combobox', { name: 'Tag' })).toBeInTheDocument();
    expect(within(filters).getByRole('combobox', { name: 'Solved' })).toBeInTheDocument();
    expect(within(filters).getByText('Category').tagName).toBe('LABEL');
    expect(await within(filters).findByTitle('Strategy')).toBeInTheDocument();
    expect(within(filters).getByTitle('Risk')).toBeInTheDocument();
    expect(within(filters).getByTitle('Solved first')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Forum (1)' })).toBeInTheDocument();
  });

  it('puts a chosen filter into the address, drops the page and keeps the control when a filter changes', async () => {
    const get = mockApi(() => result([], 0, [threadHit(5, 'A thread')], 30));
    renderAt('/search?q=size&tab=forum&page=2');
    await screen.findByRole('link', { name: 'A thread' });
    const solved = screen.getByRole('combobox', { name: 'Solved' });

    await choose('Solved', 'Only solved');

    await waitFor(() =>
      expect(screen.getByTestId('location')).toHaveTextContent('/search?q=size&tab=forum&solved=only'),
    );
    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('/api/v1/public/search', {
        params: { q: 'size', scope: 'all', page: 0, size: 20, solved: 'only' },
      }),
    );
    expect(screen.getByRole('combobox', { name: 'Solved' })).toBe(solved);

    await choose('Category', 'News');

    await waitFor(() =>
      expect(screen.getByTestId('location')).toHaveTextContent('/search?q=size&tab=forum&category=news&solved=only'),
    );
  });

  it('clears every filter when Clear filters is pressed', async () => {
    mockApi(() => result([], 0, [threadHit(5, 'A thread')], 1));
    const user = userEvent.setup();
    renderAt('/search?q=size&tab=forum&category=strategy&tag=risk&solved=only');

    await user.click(await screen.findByRole('button', { name: 'Clear filters' }));

    await waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent(/^\/search\?q=size&tab=forum$/));
    expect(screen.getByRole('button', { name: 'Clear filters' })).toBeDisabled();
  });

  it('keeps the filters out of a posts page request when the posts tab pages', async () => {
    const get = mockApi(() => result([postHit('reading', 'Reading')], 25, [], 0));

    renderAt('/search?q=read&page=2&category=strategy&solved=maybe');

    expect(await screen.findByRole('link', { name: 'Reading' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/search', {
      params: { q: 'read', scope: 'posts', page: 1, size: 20 },
    });
    expect(get).toHaveBeenCalledWith('/api/v1/public/search', {
      params: { q: 'read', scope: 'all', page: 0, size: 20, category: 'strategy' },
    });
  });
});
