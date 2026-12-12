import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { SitePageListItem } from '../types';
import { SitePagesPage } from './SitePagesPage';

const admin = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['ADMIN'], perms: ['SITE_SETTINGS'], mfa: true };

const pages: SitePageListItem[] = [
  { slug: 'about', title: 'About', updatedAt: '2026-12-11T10:00:00Z' },
  { slug: 'privacy', title: 'Privacy policy', updatedAt: '2026-12-11T10:00:00Z' },
  { slug: 'terms', title: 'Terms', updatedAt: '2026-12-11T10:00:00Z' },
];

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <SitePagesPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('SitePagesPage', () => {
  it('lists the three pages with a link to each editor when the list loads', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: pages });

    renderPage();

    expect(await screen.findByRole('link', { name: 'Privacy policy' })).toHaveAttribute('href', '/admin/pages/privacy');
    expect(screen.getByRole('link', { name: 'About' })).toHaveAttribute('href', '/admin/pages/about');
    expect(screen.getByText('/terms/')).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/admin/pages');
  });
});
