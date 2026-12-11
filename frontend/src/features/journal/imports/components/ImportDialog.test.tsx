import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { TradingAccount } from '../../accounts/types';
import type { ImportResult } from '../types';
import { ImportDialog } from './ImportDialog';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const account: TradingAccount = {
  id: 'a1',
  name: 'FTMO 100k',
  broker: 'FTMO',
  platform: 'MT5',
  kind: 'DEMO',
  currency: 'USD',
  serverUtcOffsetMinutes: 120,
  startingBalance: '100000',
  archived: false,
  loginLinked: true,
  version: 2,
};

function dryRun(loginMatches: boolean | null): ImportResult {
  return {
    format: 'MT5_HTML',
    fileName: 'report.html',
    serverUtcOffsetMinutes: 120,
    loginMatches,
    counts: { created: 1, updated: 1, refused: 1 },
    rows: [
      {
        line: 12,
        positionId: '1001',
        symbol: 'XAUUSD',
        direction: 'LONG',
        openedAt: '2026-11-02T08:00:00Z',
        closedAt: '2026-11-02T10:00:00Z',
        volume: '0.50',
        outcome: 'CREATE',
      },
      {
        line: 13,
        positionId: '1002',
        symbol: 'EURUSD',
        direction: 'SHORT',
        openedAt: '2026-11-03T08:00:00Z',
        closedAt: '2026-11-03T09:00:00Z',
        volume: '1.00',
        outcome: 'UPDATE',
      },
      {
        line: 14,
        positionId: '1003',
        symbol: 'GER40',
        outcome: 'REFUSED',
        reason: 'Unknown instrument "GER40"; add it on the Instruments page and import again.',
      },
    ],
    batch: null,
  };
}

const report = () => new File(['<html></html>'], 'report.html', { type: 'text/html' });

function renderDialog(onClose = vi.fn()) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ImportDialog account={account} onClose={onClose} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return screen.getByRole('dialog');
}

beforeEach(() => {
  useAuthStore.setState({ user: member });
  vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { timeZone: 'UTC' } });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('ImportDialog', () => {
  it('shows every dry-run row with its outcome and reason when the member checks a file', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: dryRun(true) });
    const user = userEvent.setup();
    const dialog = renderDialog();
    expect(within(dialog).getByText('UTC+02:00')).toBeInTheDocument();

    await user.upload(within(dialog).getByLabelText('Report file'), report());
    await user.click(within(dialog).getByRole('button', { name: 'Check file' }));

    expect(await within(dialog).findByText('XAUUSD')).toBeInTheDocument();
    expect(within(dialog).getByText('New')).toBeInTheDocument();
    expect(within(dialog).getByText('Update')).toBeInTheDocument();
    expect(within(dialog).getByText('Refused')).toBeInTheDocument();
    expect(within(dialog).getByText(/Unknown instrument "GER40"/)).toBeInTheDocument();
    expect(within(dialog).getByText('1 new, 1 to update, 1 refused.')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/journal/accounts/a1/imports', expect.any(FormData), {
      params: { dryRun: true, confirmAccount: false },
    });
    expect(within(dialog).getByRole('button', { name: 'Import 2 trades' })).toBeEnabled();
  });

  it('asks for confirmation and sends confirmAccount when the report is of another login', async () => {
    const post = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValueOnce({ data: dryRun(false) })
      .mockResolvedValueOnce({ data: { ...dryRun(false), batch: null } });
    const user = userEvent.setup();
    const dialog = renderDialog();
    await user.upload(within(dialog).getByLabelText('Report file'), report());
    await user.click(within(dialog).getByRole('button', { name: 'Check file' }));

    expect(await within(dialog).findByText(/another MT5 login/)).toBeInTheDocument();
    const importButton = within(dialog).getByRole('button', { name: 'Import 2 trades' });
    expect(importButton).toBeDisabled();

    await user.click(within(dialog).getByRole('button', { name: 'Import anyway' }));
    await user.click(importButton);

    await waitFor(() =>
      expect(post).toHaveBeenLastCalledWith('/api/v1/journal/accounts/a1/imports', expect.any(FormData), {
        params: { dryRun: false, confirmAccount: true },
      }),
    );
    expect(await within(dialog).findByText('Imported: 1 new, 1 updated, 1 refused.')).toBeInTheDocument();
  });

  it('asks for a file and sends nothing when none is chosen', async () => {
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    const dialog = renderDialog();

    await user.click(within(dialog).getByRole('button', { name: 'Check file' }));

    expect(await within(dialog).findByText('Choose the report file.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('names the missing column when the report layout is unknown', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(
        400,
        'IMPORT_LAYOUT_UNKNOWN',
        'The report is missing a column we need.',
        [],
        undefined,
        'The report has no column "Profit"; export the history report in English.',
      ),
    );
    const user = userEvent.setup();
    const dialog = renderDialog();
    await user.upload(within(dialog).getByLabelText('Report file'), report());
    await user.click(within(dialog).getByRole('button', { name: 'Check file' }));

    expect(await within(dialog).findByText(/no column "Profit"/)).toBeInTheDocument();
  });
});
