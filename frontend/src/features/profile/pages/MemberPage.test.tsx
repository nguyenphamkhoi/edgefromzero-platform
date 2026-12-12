import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { MemberPage } from './MemberPage';

// FRM-13's activity tabs have their own tests; these tests answer every request with the profile.
vi.mock('../../forum/activity/components/MemberActivityTabs', () => ({ MemberActivityTabs: () => null }));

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
    expect(screen.getByRole('link', { name: 'https://example.com' })).toHaveAttribute(
      'rel',
      'nofollow ugc noopener noreferrer',
    );
    expect(screen.getByText('MEMBER')).toBeInTheDocument();
    expect(screen.getByText(/Joined 5 January 2026/)).toBeInTheDocument();
    expect(document.title).toBe('Bob · EdgeFromZero');
  });

  it('shows a banned and a muted notice with the reason when the API returns sanctions', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: {
        handle: 'bob',
        displayName: 'Bob',
        avatarUrl: null,
        bio: null,
        websiteUrl: null,
        joinedAt: '2026-01-05T00:00:00Z',
        trustLevel: 1,
        roles: ['MEMBER'],
        sanctions: [
          {
            id: 's1',
            kind: 'BAN',
            reason: 'Spam posts',
            until: null,
            issuedBy: 'root',
            issuedAt: '2026-12-01T00:00:00Z',
          },
          {
            id: 's2',
            kind: 'MUTE',
            reason: 'Heated argument',
            until: '2026-12-20T10:00:00Z',
            issuedBy: 'mod',
            issuedAt: '2026-12-02T00:00:00Z',
          },
        ],
      },
    });

    renderPage('bob');

    expect(await screen.findByText('Banned permanently')).toBeInTheDocument();
    expect(screen.getByText('Reason: Spam posts (issued by root)')).toBeInTheDocument();
    expect(screen.getByText('Muted until 20 December 2026')).toBeInTheDocument();
    expect(screen.getByText('Reason: Heated argument (issued by mod)')).toBeInTheDocument();
  });

  it('shows no sanction notice when the API returns none', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: {
        handle: 'bob',
        displayName: 'Bob',
        avatarUrl: null,
        bio: null,
        websiteUrl: null,
        joinedAt: '2026-01-05T00:00:00Z',
        trustLevel: 1,
        roles: ['MEMBER'],
      },
    });

    renderPage('bob');

    expect(await screen.findByRole('heading', { name: 'Bob' })).toBeInTheDocument();
    expect(screen.queryByText(/Banned|Muted/)).not.toBeInTheDocument();
  });

  it('shows the trust level badge with the level when the member loads', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: {
        handle: 'bob',
        displayName: 'Bob',
        avatarUrl: null,
        bio: null,
        websiteUrl: null,
        joinedAt: '2026-01-05T00:00:00Z',
        trustLevel: 3,
        roles: ['MEMBER'],
      },
    });

    renderPage('bob');

    expect(await screen.findByText('Trust level 3')).toBeInTheDocument();
  });

  it('shows the not found message when the member is unknown', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', 'not found'));

    renderPage('nobody');

    expect(await screen.findByText('Member not found')).toBeInTheDocument();
  });
});
