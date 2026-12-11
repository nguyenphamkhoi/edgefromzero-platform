import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../shared/api/client';
import { useAuthStore } from '../../shared/auth/authStore';
import type { PublicSite } from '../../features/site/types';
import { PublicLayout } from './PublicLayout';

const site: PublicSite = {
  name: 'Edge Lab',
  tagline: '',
  description: '',
  socialLinks: [],
  banner: 'Maintenance tonight at 22:00 UTC',
  registrationOpen: true,
  betaBadge: true,
  beta: true,
};

function renderLayout() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <Routes>
          <Route element={<PublicLayout />}>
            <Route index element={<p>Home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('PublicLayout', () => {
  it('shows the banner, the site name and the Beta badge when the site data has them', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: site });

    renderLayout();

    expect(await screen.findByRole('status')).toHaveTextContent('Maintenance tonight at 22:00 UTC');
    expect(screen.getByRole('link', { name: 'Edge Lab' })).toHaveAttribute('href', '/');
    expect(screen.getByText('Beta')).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/public/site');
  });

  it('shows no banner and no badge when the banner is empty and the badge is off', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { ...site, banner: null, betaBadge: false } });

    renderLayout();

    expect(await screen.findByRole('link', { name: 'Edge Lab' })).toBeInTheDocument();
    expect(screen.queryByRole('status')).toBeNull();
    expect(screen.queryByText('Beta')).toBeNull();
  });

  it('shows no badge when the site is not a beta', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { ...site, beta: false } });

    renderLayout();

    expect(await screen.findByRole('link', { name: 'Edge Lab' })).toBeInTheDocument();
    expect(screen.queryByText('Beta')).toBeNull();
  });

  it('shows the default name when the site data cannot be read', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new Error('offline'));

    renderLayout();

    expect(screen.getByRole('link', { name: 'EdgeFromZero' })).toBeInTheDocument();
    expect(await screen.findByText('Home')).toBeInTheDocument();
  });

  it('links the three site pages in the footer when the site data has not loaded yet', () => {
    vi.spyOn(apiClient, 'get').mockReturnValue(new Promise(() => {}));

    renderLayout();

    const footer = screen.getByRole('navigation', { name: 'Site pages' });
    expect(within(footer).getByRole('link', { name: 'About' })).toHaveAttribute('href', '/about/');
    expect(within(footer).getByRole('link', { name: 'Privacy policy' })).toHaveAttribute('href', '/privacy/');
    expect(within(footer).getByRole('link', { name: 'Terms' })).toHaveAttribute('href', '/terms/');
  });

  it('links the search page in the header when the site data has not loaded yet', () => {
    vi.spyOn(apiClient, 'get').mockReturnValue(new Promise(() => {}));

    renderLayout();

    expect(screen.getByRole('link', { name: 'Search' })).toHaveAttribute('href', '/search/');
  });

  it('links the journal in the header when the member has JOURNAL_USE', () => {
    vi.spyOn(apiClient, 'get').mockReturnValue(new Promise(() => {}));
    useAuthStore.setState({
      user: { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false },
    });

    renderLayout();

    expect(screen.getByRole('link', { name: 'Journal' })).toHaveAttribute('href', '/journal');
    useAuthStore.setState({ accessToken: null, user: null });
  });

  it('hides the journal link when the visitor is not signed in', () => {
    vi.spyOn(apiClient, 'get').mockReturnValue(new Promise(() => {}));

    renderLayout();

    expect(screen.queryByRole('link', { name: 'Journal' })).toBeNull();
  });
});
