import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { CategoryPage } from '../pages/CategoryPage';
import { listItem, strategy } from '../testData';
import type { ReadState, ThreadListItem } from '../types';
import { JumpToUnreadLink, UnreadBadge } from './UnreadBadge';

function row(readState?: ReadState): ThreadListItem {
  return { ...listItem(7, 'Position sizing rules'), readState };
}

function renderRow(thread: ThreadListItem) {
  return render(
    <MemoryRouter>
      <UnreadBadge thread={thread} />
      <JumpToUnreadLink thread={thread} />
    </MemoryRouter>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('UnreadBadge', () => {
  it('shows the unread count and a jump link when an opened thread has unread replies', () => {
    renderRow(row({ lastReadNumber: 20, unreadCount: 3 }));

    expect(screen.getByText('3 new')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Jump to first unread' })).toHaveAttribute(
      'href',
      '/forum/t/7/position-sizing-rules?page=2#reply-21',
    );
  });

  it('shows a dot and no jump link when the thread was never opened', () => {
    renderRow(row({ lastReadNumber: null, unreadCount: 2 }));

    expect(screen.getByRole('img', { name: 'Not opened yet' })).toBeInTheDocument();
    expect(screen.queryByText('2 new')).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Jump to first unread' })).not.toBeInTheDocument();
  });

  it('shows nothing when every reply is read', () => {
    const { container } = renderRow(row({ lastReadNumber: 4, unreadCount: 0 }));

    expect(container).toBeEmptyDOMElement();
  });

  it('shows nothing when the row has no read state (a guest)', () => {
    const { container } = renderRow(row(undefined));

    expect(container).toBeEmptyDOMElement();
  });

  it('marks the category rows when the list carries read states', async () => {
    vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/v1/public/forum/categories') return { data: [strategy] };
      if (url === '/api/v1/public/forum/tags') return { data: [] };
      return {
        data: {
          items: [
            { ...listItem(1, 'An unread thread'), readState: { lastReadNumber: 0, unreadCount: 3 } },
            { ...listItem(2, 'A read thread'), readState: { lastReadNumber: 1, unreadCount: 0 } },
          ],
          page: 0,
          size: 20,
          total: 2,
        },
      };
    });
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });

    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={['/forum/c/strategy']}>
          <Routes>
            <Route path="/forum/c/:slug" element={<CategoryPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );

    expect(await screen.findByText('3 new')).toBeInTheDocument();
    expect(screen.getAllByText(/new$/)).toHaveLength(1);
    expect(screen.getByRole('link', { name: 'Jump to first unread' })).toHaveAttribute(
      'href',
      '/forum/t/1/an-unread-thread?page=1#reply-1',
    );
  });
});
