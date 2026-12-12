import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import type { Notification, NotificationPage } from '../types';
import { NotificationsPage } from './NotificationsPage';

function row(i: number, read: boolean): Notification {
  return {
    id: `n${i}`,
    type: 'REPLY_IN_WATCHED',
    title: `New reply ${i}`,
    link: `/forum/t/${i}`,
    read,
    createdAt: '2026-12-11T10:00:00Z',
  };
}

function pageOf(items: Notification[], total = items.length, page = 0): NotificationPage {
  return { items, page, size: 20, total };
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/account/notifications']}>
        <Routes>
          <Route path="/account/notifications" element={<NotificationsPage />} />
          <Route path="/forum/t/:n" element={<div>thread page</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('NotificationsPage', () => {
  it('lists the first page and sets the title when the page opens', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: pageOf([row(1, false), row(2, true)]) });

    renderPage();

    expect(await screen.findByText('New reply 1')).toBeInTheDocument();
    expect(screen.getByText('New reply 2')).toBeInTheDocument();
    expect(document.title).toBe('Notifications · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/me/notifications', {
      params: { page: 0, size: 20, unreadOnly: false },
    });
  });

  it('asks for unread rows only when the filter is ticked', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: pageOf([]) });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('No notifications yet.');

    await user.click(screen.getByRole('checkbox', { name: 'Unread only' }));

    expect(await screen.findByText('No unread notifications.')).toBeInTheDocument();
    expect(get).toHaveBeenLastCalledWith('/api/v1/me/notifications', {
      params: { page: 0, size: 20, unreadOnly: true },
    });
  });

  it('asks for the next page when the pager is used', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: pageOf([row(1, true)], 45) });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('New reply 1');

    await user.click(screen.getByRole('button', { name: 'Next Page' }));

    await waitFor(() =>
      expect(get).toHaveBeenLastCalledWith('/api/v1/me/notifications', {
        params: { page: 1, size: 20, unreadOnly: false },
      }),
    );
  });

  it('marks a row read and opens its link when it is clicked', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: pageOf([row(1, false)]) });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 204 });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByText('New reply 1'));

    expect(post).toHaveBeenCalledWith('/api/v1/me/notifications/n1/read');
    expect(await screen.findByText('thread page')).toBeInTheDocument();
  });

  it('marks every row read and loads the list again when "Mark all as read" is pressed', async () => {
    let read = false;
    const get = vi.spyOn(apiClient, 'get').mockImplementation(() => Promise.resolve({ data: pageOf([row(1, read)]) }));
    const post = vi.spyOn(apiClient, 'post').mockImplementation(() => {
      read = true;
      return Promise.resolve({ data: { marked: 1 } });
    });
    const user = userEvent.setup();
    renderPage();
    expect(await screen.findByText(/· Unread/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Mark all as read' }));

    expect(post).toHaveBeenCalledWith('/api/v1/me/notifications/read-all');
    await waitFor(() => expect(get).toHaveBeenCalledTimes(2));
    await waitFor(() => expect(screen.queryByText(/· Unread/)).not.toBeInTheDocument());
  });

  it('shows an error when the list cannot be loaded', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new Error('network'));

    renderPage();

    expect(await screen.findByText('Your notifications could not be loaded.')).toBeInTheDocument();
  });
});
