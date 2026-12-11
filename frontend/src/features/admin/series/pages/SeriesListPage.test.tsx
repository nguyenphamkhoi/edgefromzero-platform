import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { SeriesDetail, SeriesListPage as SeriesPage } from '../types';
import { SeriesListPage } from './SeriesListPage';

const author = { id: 'u1', handle: 'ann', displayName: 'Ann', roles: ['AUTHOR'], perms: ['POST_WRITE'], mfa: true };
const member = { ...author, roles: ['MEMBER'], perms: [] };

const page: SeriesPage = {
  page: 0,
  size: 25,
  total: 1,
  items: [{ id: 's1', slug: 'risk-basics', title: 'Risk basics', status: 'completed', lessonCount: 4 }],
};

const created: SeriesDetail = {
  id: 's2',
  slug: 'backtesting',
  title: 'Backtesting',
  description: '',
  status: 'ongoing',
  lessons: [],
  createdAt: '2026-12-11T10:00:00Z',
  updatedAt: '2026-12-11T10:00:00Z',
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/admin/series']}>
        <Routes>
          <Route path="/admin/series" element={<SeriesListPage />} />
          <Route path="/admin/series/:id" element={<p>editor opened</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('SeriesListPage', () => {
  it('lists the series with their status and lesson count when the list loads', async () => {
    useAuthStore.setState({ user: author });
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });

    renderPage();

    expect(await screen.findByRole('link', { name: 'Risk basics' })).toHaveAttribute('href', '/admin/series/s1');
    expect(screen.getByText('Completed')).toBeInTheDocument();
    expect(screen.getByText('4')).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/series', { params: { page: 0, size: 25 } });
  });

  it('creates a series without a slug and opens its page when the form is valid', async () => {
    useAuthStore.setState({ user: author });
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: created });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'New series' }));
    await user.type(screen.getByLabelText('Title'), 'Backtesting');
    await user.click(screen.getByRole('button', { name: 'Create' }));

    expect(await screen.findByText('editor opened')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/series', {
      title: 'Backtesting',
      description: '',
      status: 'ongoing',
    });
  });

  it('shows the slug conflict and stays open when the slug is taken', async () => {
    useAuthStore.setState({ user: author });
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'SERIES_SLUG_TAKEN', errorMessage('SERIES_SLUG_TAKEN')),
    );
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'New series' }));
    await user.type(screen.getByLabelText('Title'), 'Risk basics');
    await user.type(screen.getByLabelText('Slug'), 'risk-basics');
    await user.click(screen.getByRole('button', { name: 'Create' }));

    expect(await screen.findByText(errorMessage('SERIES_SLUG_TAKEN'))).toBeInTheDocument();
    expect(screen.queryByText('editor opened')).toBeNull();
  });

  it('refuses an invalid slug without calling the API when the form is checked', async () => {
    useAuthStore.setState({ user: author });
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'New series' }));
    await user.type(screen.getByLabelText('Title'), 'Risk');
    await user.type(screen.getByLabelText('Slug'), 'Bad Slug');
    await user.click(screen.getByRole('button', { name: 'Create' }));

    expect(
      await screen.findByText('Use lowercase letters and digits, words joined by single dashes.'),
    ).toBeInTheDocument();
    await waitFor(() => expect(post).not.toHaveBeenCalled());
  });

  it('shows a warning and no list when the user lacks POST_WRITE', () => {
    useAuthStore.setState({ user: member });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not manage series.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
