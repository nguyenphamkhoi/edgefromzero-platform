import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { SeriesDetail, SeriesListPage } from '../types';
import { SeriesEditorPage } from './SeriesEditorPage';

const author = { id: 'u1', handle: 'ann', displayName: 'Ann', roles: ['AUTHOR'], perms: ['POST_WRITE'], mfa: true };

const detail: SeriesDetail = {
  id: 's1',
  slug: 'risk-basics',
  title: 'Risk basics',
  description: 'How to size and stop.',
  status: 'ongoing',
  lessons: [
    { position: 1, postId: 'p1', slug: 'stops', title: 'Stops', status: 'PUBLISHED' },
    { position: 2, postId: 'p2', slug: 'sizing', title: 'Sizing', status: 'DRAFT' },
  ],
  createdAt: '2026-12-11T10:00:00Z',
  updatedAt: '2026-12-11T10:00:00Z',
};

const list: SeriesListPage = {
  page: 0,
  size: 100,
  total: 2,
  items: [
    { id: 's1', slug: 'risk-basics', title: 'Risk basics', status: 'ongoing', lessonCount: 2 },
    { id: 's2', slug: 'backtesting', title: 'Backtesting', status: 'completed', lessonCount: 3 },
  ],
};

function mockGets() {
  return vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/v1/series/s1') return { data: detail };
    if (url === '/api/v1/series') return { data: list };
    throw new Error(`unexpected GET ${url}`);
  });
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/admin/series/s1']}>
        <Routes>
          <Route path="/admin/series/:id" element={<SeriesEditorPage />} />
          <Route path="/admin/series" element={<p>series list</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: author }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('SeriesEditorPage', () => {
  it('shows the fields, the fixed slug and every lesson with its post status when the series loads', async () => {
    mockGets();

    renderPage();

    expect(await screen.findByDisplayValue('Risk basics')).toBeInTheDocument();
    expect(screen.getByLabelText('Slug')).toBeDisabled();
    expect(screen.getByRole('link', { name: 'Stops' })).toHaveAttribute('href', '/admin/posts/p1');
    expect(screen.getByText('Draft')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Move up Stops' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Move down Sizing' })).toBeDisabled();
  });

  it('moves a lesson down by placing it one position later when Move down is pressed', async () => {
    mockGets();
    const put = vi
      .spyOn(apiClient, 'put')
      .mockResolvedValue({ data: { ...detail, lessons: [...detail.lessons].reverse() } });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Move down Stops' }));

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/v1/series/s1/lessons/p1', { position: 2 }));
  });

  it('saves the title, description and status without the slug when the form is submitted', async () => {
    mockGets();
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { ...detail, title: 'Risk first' } });
    const user = userEvent.setup();
    renderPage();

    const title = await screen.findByDisplayValue('Risk basics');
    await user.clear(title);
    await user.type(title, 'Risk first');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/series/s1', {
        title: 'Risk first',
        description: 'How to size and stop.',
        status: 'ongoing',
      }),
    );
    expect(await screen.findByText('Saved.')).toBeInTheDocument();
  });

  it('removes a lesson after the confirmation when Remove is pressed', async () => {
    mockGets();
    const remove = vi.spyOn(apiClient, 'delete').mockResolvedValue({ data: undefined });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Remove Sizing' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/The post itself stays as it is/)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Remove' }));

    await waitFor(() => expect(remove).toHaveBeenCalledWith('/api/v1/series/s1/lessons/p2'));
  });

  it('moves a lesson to the end of the chosen series when the move dialog is confirmed', async () => {
    mockGets();
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { ...detail, id: 's2' } });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Move Stops to another series' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('combobox', { name: 'Target series' }));
    await user.click(await screen.findByTitle('Backtesting'));
    await user.click(within(dialog).getByRole('button', { name: 'Move' }));

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/v1/series/s2/lessons/p1', { position: 4 }));
  });

  it('shows the conflict inside the dialog when a series with lessons is deleted', async () => {
    mockGets();
    vi.spyOn(apiClient, 'delete').mockRejectedValue(
      new ApiError(409, 'SERIES_NOT_EMPTY', errorMessage('SERIES_NOT_EMPTY')),
    );
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Delete series' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));

    expect(await within(dialog).findByText(errorMessage('SERIES_NOT_EMPTY'))).toBeInTheDocument();
    expect(screen.queryByText('series list')).toBeNull();
  });

  it('says the series does not exist when the API answers 404', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', errorMessage('NOT_FOUND')));

    renderPage();

    expect(await screen.findByText('This series does not exist.')).toBeInTheDocument();
  });
});
