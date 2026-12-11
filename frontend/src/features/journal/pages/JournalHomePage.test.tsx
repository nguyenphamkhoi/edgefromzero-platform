import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { JournalHomePage } from './JournalHomePage';

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <JournalHomePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('JournalHomePage', () => {
  it('offers to add the first account when the member has none', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { items: [], page: 0, size: 1, total: 0 } });

    renderPage();

    expect(await screen.findByRole('link', { name: 'Add your first account' })).toHaveAttribute(
      'href',
      '/journal/accounts',
    );
    expect(document.title).toBe('Journal · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/journal/accounts', { params: { archived: 'all', page: 0, size: 1 } });
  });

  it('counts the accounts and links the sections when the member has some', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { items: [], page: 0, size: 1, total: 2 } });

    renderPage();

    expect(await screen.findByText('You journal 2 trading accounts.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Check your instruments' })).toHaveAttribute(
      'href',
      '/journal/instruments',
    );
  });
});
