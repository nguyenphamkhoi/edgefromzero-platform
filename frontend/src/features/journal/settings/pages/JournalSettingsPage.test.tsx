import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { JournalSettings } from '../types';
import { JournalSettingsPage } from './JournalSettingsPage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const defaults: JournalSettings = { requirePlan: false, minutesAfterLoss: 30, maxTradesPerDay: 3 };

function renderPage() {
  vi.spyOn(apiClient, 'get').mockResolvedValue({ data: defaults });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <JournalSettingsPage />
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: member }));

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('JournalSettingsPage', () => {
  it('shows the defaults and saves the changed settings when the form is valid', async () => {
    const put = vi
      .spyOn(apiClient, 'put')
      .mockResolvedValue({ data: { requirePlan: true, minutesAfterLoss: 0, maxTradesPerDay: 5 } });
    const user = userEvent.setup();
    renderPage();

    const minutes = await screen.findByLabelText('Minutes after a loss');
    expect(minutes).toHaveValue('30');
    expect(screen.getByLabelText('Trades per day')).toHaveValue('3');
    await user.click(screen.getByRole('switch', { name: 'Require a plan' }));
    await user.clear(minutes);
    await user.type(minutes, '0');
    await user.clear(screen.getByLabelText('Trades per day'));
    await user.type(screen.getByLabelText('Trades per day'), '5');
    await user.click(screen.getByRole('button', { name: 'Save settings' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/journal/settings', {
        requirePlan: true,
        minutesAfterLoss: 0,
        maxTradesPerDay: 5,
      }),
    );
    expect(await screen.findByText('Settings saved.')).toBeInTheDocument();
    expect(document.title).toBe('Journal settings · EdgeFromZero');
  });

  it('shows the field error and sends nothing when a limit is out of range', async () => {
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderPage();

    const trades = await screen.findByLabelText('Trades per day');
    await user.clear(trades);
    await user.type(trades, '101');
    await user.click(screen.getByRole('button', { name: 'Save settings' }));

    expect(
      await screen.findByText('Enter a number of trades from 0 to 100 (0 turns the alert off).'),
    ).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });
});
