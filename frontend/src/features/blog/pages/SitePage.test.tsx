import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { errorMessage } from '../../../shared/api/errorMessages';
import { TITLE_SUFFIX } from '../../../shared/hooks/usePageTitle';
import type { PublicSitePage } from '../types';
import { SitePage } from './SitePage';

const privacy: PublicSitePage = {
  slug: 'privacy',
  title: 'Privacy policy',
  bodyHtml: '<p>We keep <strong>little</strong>.</p>',
  updatedAt: '2026-12-11T10:00:00Z',
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <SitePage slug="privacy" />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('SitePage', () => {
  it('shows the title and the stored text when the page loads', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: privacy });

    renderPage();

    expect(await screen.findByRole('heading', { level: 1, name: 'Privacy policy' })).toBeInTheDocument();
    expect(screen.getByText('little')).toBeInTheDocument();
    expect(document.title).toBe('Privacy policy' + TITLE_SUFFIX);
    expect(get).toHaveBeenCalledWith('/api/v1/public/pages/privacy');
  });

  it('shows the not-found page when the API answers 404', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', errorMessage('NOT_FOUND')));

    renderPage();

    expect(await screen.findByText('Page not found')).toBeInTheDocument();
  });

  it('shows the error when the API fails otherwise', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', 'The server failed.'));

    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent('The server failed.');
  });
});
