import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { Mistake, TradeMistake } from '../types';
import { TradeMistakesPanel } from './TradeMistakesPanel';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const active: Mistake[] = [
  {
    id: 'm1',
    group: 'EXECUTION',
    name: 'Early exit',
    isDefault: true,
    retired: false,
    mergedIntoId: null,
    tradeCount: 1,
  },
  {
    id: 'm2',
    group: 'PSYCHOLOGY',
    name: 'FOMO entry',
    isDefault: true,
    retired: false,
    mergedIntoId: null,
    tradeCount: 0,
  },
];
const stored: TradeMistake[] = [
  { mistakeId: 'm1', group: 'EXECUTION', name: 'Early exit', costR: '0.5', retired: false },
  { mistakeId: 'm9', group: 'PLAN', name: 'Old habit', costR: null, retired: true },
];

function renderPanel() {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
    Promise.resolve({ data: url === '/api/v1/journal/trades/t1/mistakes' ? stored : active }),
  );
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <TradeMistakesPanel tradeId="t1" />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: member }));

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('TradeMistakesPanel', () => {
  it('shows the stored mistakes checked with their costs, a retired one with its badge, when the trade has them', async () => {
    renderPanel();

    expect(await screen.findByRole('checkbox', { name: 'Early exit' })).toBeChecked();
    expect(screen.getByLabelText('Cost in R of Early exit')).toHaveValue('0.5');
    expect(screen.getByRole('checkbox', { name: 'Old habit' })).toBeChecked();
    expect(screen.getByText('Retired')).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'FOMO entry' })).not.toBeChecked();
  });

  it('accepts a cost with 4 decimals and sends the whole set when the member saves', async () => {
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: stored });
    const user = userEvent.setup();
    renderPanel();

    const cost = await screen.findByLabelText('Cost in R of Early exit');
    await user.clear(cost);
    await user.type(cost, '1.2345');
    await user.click(screen.getByRole('checkbox', { name: 'FOMO entry' }));
    await user.click(screen.getByRole('button', { name: 'Save mistakes' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/journal/trades/t1/mistakes', {
        items: [
          { mistakeId: 'm1', costR: '1.2345' },
          { mistakeId: 'm9', costR: null },
          { mistakeId: 'm2', costR: null },
        ],
      }),
    );
    expect(await screen.findByText('Saved.')).toBeInTheDocument();
  });

  it('shows the cost error and sends nothing when the cost has 5 decimals', async () => {
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderPanel();

    const cost = await screen.findByLabelText('Cost in R of Early exit');
    await user.clear(cost);
    await user.type(cost, '1.23456');
    await user.click(screen.getByRole('button', { name: 'Save mistakes' }));

    expect(await screen.findByText('Enter 0 to 100 R with at most 4 decimals, or leave it empty.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('shows the server refusal when a retired mistake cannot be added', async () => {
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(409, 'MISTAKE_RETIRED', errorMessage('MISTAKE_RETIRED')));
    const user = userEvent.setup();
    renderPanel();

    await user.click(await screen.findByRole('button', { name: 'Save mistakes' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(errorMessage('MISTAKE_RETIRED'));
  });
});
