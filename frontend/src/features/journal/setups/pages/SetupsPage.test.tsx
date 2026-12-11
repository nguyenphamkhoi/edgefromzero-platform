import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { Setup, SetupPage } from '../types';
import { SetupsPage } from './SetupsPage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const breakout: Setup = {
  id: 's1',
  name: 'Breakout',
  description: 'Range break with a retest.',
  timeframes: ['M15', 'H4'],
  rules: ['Trend on H4', 'Retest holds'],
  confluences: ['London open'],
  active: true,
  version: 2,
};

const page = (items: Setup[]): { data: SetupPage } => ({ data: { items, page: 0, size: 24, total: items.length } });

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <SetupsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: member }));

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('SetupsPage', () => {
  it('shows each active setup as a card with its timeframes, rule count and badge when the member opens it', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue(page([breakout]));

    renderPage();

    const card = (await screen.findByRole('link', { name: 'Breakout' })).closest('.ant-card') as HTMLElement;
    expect(within(card).getByText('H4')).toBeInTheDocument();
    expect(within(card).getByText('2 rules · 1 confluence')).toBeInTheDocument();
    expect(within(card).getByText('Active')).toBeInTheDocument();
    expect(document.title).toBe('Setups · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/journal/setups', { params: { active: 'true', page: 0, size: 24 } });
  });

  it('asks for the retired setups when the member picks the Retired filter', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue(page([breakout]));
    const user = userEvent.setup();
    renderPage();
    await screen.findByRole('link', { name: 'Breakout' });

    await user.click(screen.getByText('Retired'));

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('/api/v1/journal/setups', { params: { active: 'false', page: 0, size: 24 } }),
    );
  });

  it('sends the setup with active false and the loaded version when the member retires it', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([breakout]));
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { ...breakout, active: false, version: 3 } });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Retire Breakout' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/journal/setups/s1', {
        name: 'Breakout',
        description: 'Range break with a retest.',
        timeframes: ['M15', 'H4'],
        rules: ['Trend on H4', 'Retest holds'],
        confluences: ['London open'],
        active: false,
        version: 2,
      }),
    );
  });

  it('keeps the dialog open with the reason when the server refuses to delete a setup used by a trade', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([breakout]));
    const remove = vi
      .spyOn(apiClient, 'delete')
      .mockRejectedValue(new ApiError(409, 'SETUP_IN_USE', errorMessage('SETUP_IN_USE')));
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Delete Breakout' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      'A trade uses this setup, so it cannot be deleted. Retire it instead.',
    );
    expect(remove).toHaveBeenCalledWith('/api/v1/journal/setups/s1');
  });

  it('invites the member to add a first setup when there is none', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([]));

    renderPage();

    expect(await screen.findByText('No setups yet. Add your first setup.')).toBeInTheDocument();
  });
});
