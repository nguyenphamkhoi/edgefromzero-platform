import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { TradingAccount, TradingAccountPage } from '../types';
import { AccountsPage } from './AccountsPage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const ftmo: TradingAccount = {
  id: 'a1',
  name: 'FTMO 100k',
  broker: 'FTMO',
  platform: 'MT5',
  kind: 'DEMO',
  currency: 'USD',
  serverUtcOffsetMinutes: 120,
  startingBalance: '100000',
  archived: false,
  loginLinked: false,
  version: 2,
};

const page = (items: TradingAccount[]): { data: TradingAccountPage } => ({
  data: { items, page: 0, size: 50, total: items.length },
});

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AccountsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: member }));

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('AccountsPage', () => {
  it('lists the active accounts with their offset and title when the member opens it', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue(page([ftmo]));

    renderPage();

    expect(await screen.findByText('FTMO 100k')).toBeInTheDocument();
    expect(screen.getByText('UTC+02:00')).toBeInTheDocument();
    expect(screen.getByText('Demo')).toBeInTheDocument();
    expect(document.title).toBe('Trading accounts · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/journal/accounts', {
      params: { archived: 'false', page: 0, size: 50 },
    });
  });

  it('asks for the archived accounts when the member picks the Archived filter', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue(page([ftmo]));
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('FTMO 100k');

    await user.click(screen.getByText('Archived'));

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('/api/v1/journal/accounts', {
        params: { archived: 'true', page: 0, size: 50 },
      }),
    );
  });

  it('shows the field errors and sends nothing when the new account breaks the rules', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([]));
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'New account' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Starting balance'), '12.34567');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    expect(await within(dialog).findByText('Enter a name.')).toBeInTheDocument();
    expect(
      within(dialog).getByText('Enter an amount of 0 or more with at most 4 decimals, such as 10000.00.'),
    ).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('creates the account with the balance as a decimal string and no blank broker when the form is valid', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([]));
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: ftmo });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'New account' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Name'), 'FTMO 100k');
    await user.type(within(dialog).getByLabelText('Starting balance'), '100000.50');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/journal/accounts', {
        name: 'FTMO 100k',
        broker: null,
        platform: 'MT5',
        kind: 'DEMO',
        currency: 'USD',
        serverUtcOffsetMinutes: 0,
        startingBalance: '100000.50',
      }),
    );
  });

  it('shows the server refusal in the dialog when the name is taken', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([]));
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'ACCOUNT_NAME_TAKEN', errorMessage('ACCOUNT_NAME_TAKEN')),
    );
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'New account' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Name'), 'FTMO 100k');
    await user.type(within(dialog).getByLabelText('Starting balance'), '1000');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(errorMessage('ACCOUNT_NAME_TAKEN'));
  });

  it('sends the account with archived set and the loaded version when the member archives it', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([ftmo]));
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { ...ftmo, archived: true, version: 3 } });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Archive FTMO 100k' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/journal/accounts/a1', {
        name: 'FTMO 100k',
        broker: 'FTMO',
        platform: 'MT5',
        kind: 'DEMO',
        currency: 'USD',
        serverUtcOffsetMinutes: 120,
        startingBalance: '100000',
        archived: true,
        version: 2,
      }),
    );
  });

  it('keeps the dialog open with the reason when the server refuses to delete an account with trades', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue(page([ftmo]));
    const remove = vi
      .spyOn(apiClient, 'delete')
      .mockRejectedValue(new ApiError(409, 'ACCOUNT_IN_USE', errorMessage('ACCOUNT_IN_USE')));
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Delete FTMO 100k' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      'Trades use this account, so it cannot be deleted. Archive it instead.',
    );
    expect(remove).toHaveBeenCalledWith('/api/v1/journal/accounts/a1');
  });
});
