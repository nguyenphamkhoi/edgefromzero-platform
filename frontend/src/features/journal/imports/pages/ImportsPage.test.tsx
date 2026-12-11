import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { ImportBatch, ImportBatchPage, ImportDetail } from '../types';
import { ImportsPage } from './ImportsPage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const batch: ImportBatch = {
  id: 'b1',
  accountId: 'a1',
  accountName: 'FTMO 100k',
  format: 'MT5_HTML',
  fileName: 'report.html',
  createdCount: 3,
  updatedCount: 1,
  refusedCount: 2,
  createdAt: '2026-11-05T10:00:00Z',
  undoneAt: null,
};

const list: ImportBatchPage = { items: [batch], page: 0, size: 20, total: 1 };
const detail: ImportDetail = { batch, rows: [], createdTradesWithNotes: 2 };

function mockGet() {
  return vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    if (url === '/api/v1/me') return Promise.resolve({ data: { timeZone: 'UTC' } });
    if (url === '/api/v1/journal/imports/b1') return Promise.resolve({ data: detail });
    return Promise.resolve({ data: list });
  });
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ImportsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: member }));

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('ImportsPage', () => {
  it('lists the batches with their counts when the member opens it', async () => {
    const get = mockGet();

    renderPage();

    expect(await screen.findByText('FTMO 100k')).toBeInTheDocument();
    expect(screen.getByText('MT5 report (HTML)')).toBeInTheDocument();
    expect(document.title).toBe('Imports · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/journal/imports', { params: { page: 0, size: 20 } });
  });

  it('asks first and names the trades with notes before it undoes an import', async () => {
    mockGet();
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { deletedTrades: 3 } });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Undo report.html' }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText(/deletes the 3 trades it created/)).toBeInTheDocument();
    expect(within(dialog).getByText('2 created trades have notes; they are deleted too.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();

    await user.click(within(dialog).getByRole('button', { name: 'Undo import' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/journal/imports/b1/undo'));
  });

  it('shows no undo button when the batch was already undone', async () => {
    vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
      Promise.resolve({
        data:
          url === '/api/v1/me'
            ? { timeZone: 'UTC' }
            : { ...list, items: [{ ...batch, undoneAt: '2026-11-06T10:00:00Z' }] },
      }),
    );

    renderPage();

    expect(await screen.findByText('Undone')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Undo report.html' })).not.toBeInTheDocument();
  });
});
