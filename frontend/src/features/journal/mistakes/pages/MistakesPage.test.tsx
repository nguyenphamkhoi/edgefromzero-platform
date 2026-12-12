import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { AxiosRequestConfig } from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { Mistake } from '../types';
import { MistakesPage } from './MistakesPage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const fomo: Mistake = {
  id: 'm1',
  group: 'PSYCHOLOGY',
  name: 'FOMO entry',
  isDefault: true,
  retired: false,
  mergedIntoId: null,
  tradeCount: 3,
};
const chased: Mistake = { ...fomo, id: 'm2', name: 'Chased the move', isDefault: false, tradeCount: 1 };
const oversized: Mistake = { ...fomo, id: 'm3', group: 'RISK', name: 'Oversized', tradeCount: 0 };
const old: Mistake = { ...fomo, id: 'm4', name: 'Old habit', isDefault: false, retired: true, tradeCount: 2 };

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <MistakesPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  useAuthStore.setState({ user: member });
  vi.spyOn(apiClient, 'get').mockImplementation((_url: string, config?: AxiosRequestConfig) =>
    Promise.resolve({
      data: (config?.params as { includeRetired?: boolean } | undefined)?.includeRetired
        ? [oversized, chased, fomo, old]
        : [oversized, chased, fomo],
    }),
  );
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('MistakesPage', () => {
  it('lists the mistakes in their group columns with the default badge and trade counts when the member opens it', async () => {
    renderPage();

    expect(await screen.findByText('FOMO entry')).toBeInTheDocument();
    const psychology = screen.getByRole('group', { name: 'Psychology mistakes' });
    expect(within(psychology).getByText('FOMO entry')).toBeInTheDocument();
    expect(within(psychology).getByText('Default')).toBeInTheDocument();
    expect(within(psychology).getByText('3 trades')).toBeInTheDocument();
    expect(within(screen.getByRole('group', { name: 'Risk mistakes' })).getByText('Oversized')).toBeInTheDocument();
    expect(document.title).toBe('Mistakes · EdgeFromZero');
    expect(apiClient.get).toHaveBeenCalledWith('/api/v1/journal/mistakes', { params: { includeRetired: false } });
  });

  it('offers only the other active mistakes in the merge dialog when retired ones are shown too', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { movedTrades: 3 } });
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByRole('switch'));
    expect(await screen.findByText('Old habit')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Merge FOMO entry into another mistake' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('combobox'));
    await screen.findByTitle('Oversized (Risk)');
    const options = Array.from(document.querySelectorAll('.ant-select-item-option'));
    expect(options.map((option) => option.getAttribute('title'))).toEqual([
      'Oversized (Risk)',
      'Chased the move (Psychology)',
    ]);
    await user.click(screen.getByTitle('Chased the move (Psychology)'));
    await user.click(within(dialog).getByRole('button', { name: 'Merge' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/v1/journal/mistakes/m1/merge', { targetId: 'm2' }));
    expect(await screen.findByText('“FOMO entry” was merged; 3 trades moved.')).toBeInTheDocument();
  });

  it('sends the new mistake with its group when the member creates one', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { ...oversized, id: 'm9' } });
    const user = userEvent.setup();
    renderPage();

    const newRisk = await screen.findByRole('button', { name: 'New risk mistake' });
    // The page is blurred and takes no clicks while the list loads.
    await waitFor(() => expect(document.querySelector('.ant-spin-blur')).toBeNull());
    await user.click(newRisk);
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Name'), 'No stop at all');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/journal/mistakes', { group: 'RISK', name: 'No stop at all' }),
    );
  });

  it('retires a mistake and shows the refusal when its name is taken on rename', async () => {
    const put = vi
      .spyOn(apiClient, 'put')
      .mockResolvedValueOnce({ data: { ...oversized, retired: true } })
      .mockRejectedValueOnce(new ApiError(409, 'MISTAKE_NAME_TAKEN', errorMessage('MISTAKE_NAME_TAKEN')));
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Retire Oversized' }));
    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/journal/mistakes/m3', {
        group: 'RISK',
        name: 'Oversized',
        retired: true,
      }),
    );

    await user.click(screen.getByRole('button', { name: 'Edit FOMO entry' }));
    const dialog = await screen.findByRole('dialog');
    const name = within(dialog).getByLabelText('Name');
    await user.clear(name);
    await user.type(name, 'Oversized');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(errorMessage('MISTAKE_NAME_TAKEN'));
  });
});
