import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import { AdminHomePage } from '../../pages/AdminHomePage';
import type { Dashboard } from '../types';

const NOW = Date.parse('2026-12-11T12:00:00Z');

const admin = {
  id: 'u1',
  handle: 'root',
  displayName: 'Root',
  roles: ['ADMIN'],
  perms: ['DASHBOARD_VIEW', 'EMAIL_HEALTH', 'POST_PUBLISH', 'POST_WRITE', 'MODERATION_QUEUE'],
  mfa: true,
};

const full: Dashboard = {
  generatedAt: '2026-12-11T11:59:00Z',
  members: { total: 1204, newThisWeek: 17 },
  posts: { published: 88, inReview: 3, scheduled: 2, viewsLast7Days: 4321 },
  forum: { threadsLast7Days: 12, repliesLast7Days: 40, openReports: 5 },
  email: { sentToday: 30, dailyLimit: 100, failed: 4 },
  deadLetters: [
    { module: 'identity', count: 0 },
    { module: 'forum', count: 2 },
  ],
  backup: { status: 'ok', at: '2026-12-11T03:00:00Z', detail: 'dump 12 MB' },
  restoreTest: { status: 'failed', at: '2026-12-11T04:00:00Z', detail: 'checksum mismatch' },
};

const author: Dashboard = {
  ...full,
  forum: { threadsLast7Days: 12, repliesLast7Days: 40, openReports: null },
  email: null,
  deadLetters: null,
  backup: null,
  restoreTest: null,
};

function mockGet(dashboard: Dashboard) {
  return vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/v1/admin/dashboard') return { data: dashboard };
    if (url === '/api/v1/me') return { data: { timeZone: 'UTC' } };
    throw new Error(`unexpected ${url}`);
  });
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AdminHomePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function tone(cardTitle: string): string | null {
  const heading = screen.getByRole('heading', { name: cardTitle });
  const card = heading.closest('.ant-card');
  return card?.querySelector('[data-tone]')?.getAttribute('data-tone') ?? null;
}

beforeEach(() => {
  vi.spyOn(Date, 'now').mockReturnValue(NOW);
  useAuthStore.setState({ user: admin });
});
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('DashboardPage', () => {
  it('draws every card from a full response when the member holds DASHBOARD_VIEW and EMAIL_HEALTH', async () => {
    const get = mockGet(full);

    renderPage();

    expect(await screen.findByRole('heading', { name: 'Members' })).toBeInTheDocument();
    for (const title of ['Overview', 'Posts', 'Forum', 'Email', 'Dead letters', 'Backup', 'Restore test']) {
      expect(screen.getByRole('heading', { name: title })).toBeInTheDocument();
    }
    expect(screen.getByText((1204).toLocaleString())).toBeInTheDocument();
    expect(screen.getByText('30 of 100 sent today')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Emails sent today against the daily cap' })).toHaveAttribute(
      'aria-valuenow',
      '30',
    );
    expect(screen.getByRole('table', { name: 'Dead letters per module' })).toBeInTheDocument();
    expect(screen.getByText('checksum mismatch')).toBeInTheDocument();
    expect(document.title).toBe('Admin · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/admin/dashboard');
  });

  it('leaves out the cards and the open reports when the API answers null for them', async () => {
    mockGet(author);

    renderPage();

    expect(await screen.findByRole('heading', { name: 'Forum' })).toBeInTheDocument();
    for (const title of ['Email', 'Dead letters', 'Backup', 'Restore test']) {
      expect(screen.queryByRole('heading', { name: title })).not.toBeInTheDocument();
    }
    expect(screen.queryByText('Open reports')).not.toBeInTheDocument();
  });

  it('colours the backup green and the restore test red when both ran within 26 hours', async () => {
    mockGet(full);

    renderPage();

    await screen.findByRole('heading', { name: 'Backup' });
    expect(tone('Backup')).toBe('ok');
    expect(tone('Restore test')).toBe('failed');
  });

  it('colours a run amber when it is older than 26 hours and grey when its status is unknown', async () => {
    mockGet({
      ...full,
      backup: { status: 'ok', at: '2026-12-10T09:00:00Z', detail: null },
      restoreTest: { status: 'unknown', at: null, detail: null },
    });

    renderPage();

    await screen.findByRole('heading', { name: 'Backup' });
    expect(tone('Backup')).toBe('stale');
    expect(screen.getByText('ok, older than 26 hours')).toBeInTheDocument();
    expect(tone('Restore test')).toBe('unknown');
  });

  it('links each count to its page when the member holds the permissions', async () => {
    mockGet(full);

    renderPage();

    expect(await screen.findByRole('link', { name: 'In review: 3' })).toHaveAttribute('href', '/admin/review');
    expect(screen.getByRole('link', { name: 'Open reports: 5' })).toHaveAttribute('href', '/admin/moderation');
    expect(screen.getByRole('link', { name: 'Failed: 4' })).toHaveAttribute('href', '/admin/email-health');
    expect(screen.getByRole('link', { name: 'Dead letters in forum: 2' })).toHaveAttribute(
      'href',
      '/admin/email-health',
    );
    expect(screen.getByRole('link', { name: `Views, last 7 days: ${(4321).toLocaleString()}` })).toHaveAttribute(
      'href',
      '/admin/posts',
    );
  });

  it('shows the count without a link when the member lacks the page permission', async () => {
    useAuthStore.setState({ user: { ...admin, perms: ['DASHBOARD_VIEW', 'POST_WRITE'] } });
    mockGet(author);

    renderPage();

    await screen.findByRole('heading', { name: 'Posts' });
    expect(screen.queryByRole('link', { name: 'In review: 3' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: `Views, last 7 days: ${(4321).toLocaleString()}` })).toBeInTheDocument();
  });

  it('keeps the plain heading and fetches nothing when the member lacks DASHBOARD_VIEW', async () => {
    useAuthStore.setState({ user: { ...admin, perms: ['POST_WRITE'] } });
    const get = mockGet(full);

    renderPage();

    expect(screen.getByRole('heading', { name: 'Administration' })).toBeInTheDocument();
    await waitFor(() => expect(document.title).toBe('Admin · EdgeFromZero'));
    expect(get).not.toHaveBeenCalled();
  });
});
