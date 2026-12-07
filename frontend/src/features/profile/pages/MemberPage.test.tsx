import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { MemberPage } from './MemberPage';

function renderPage(handle: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[`/members/${handle}`]}>
        <Routes>
          <Route path="members/:handle" element={<MemberPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('MemberPage', () => {
  it('shows the public fields and links the website with nofollow when the member exists', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: {
        handle: 'bob',
        displayName: 'Bob',
        avatarUrl: null,
        bio: '<b>not bold</b>',
        websiteUrl: 'https://example.com',
        joinedAt: '2026-01-05T00:00:00Z',
        trustLevel: 1,
        roles: ['MEMBER'],
      },
    });

    renderPage('bob');

    expect(await screen.findByRole('heading', { name: 'Bob' })).toBeInTheDocument();
    expect(screen.getByText('<b>not bold</b>')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'https://example.com' })).toHaveAttribute('rel', 'nofollow noopener');
    expect(screen.getByText('MEMBER')).toBeInTheDocument();
    expect(screen.getByText(/Joined 5 January 2026/)).toBeInTheDocument();
    expect(document.title).toBe('Bob · EdgeFromZero');
  });

  it('shows the not found message when the member is unknown', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', 'not found'));

    renderPage('nobody');

    expect(await screen.findByText('Member not found')).toBeInTheDocument();
  });
});
