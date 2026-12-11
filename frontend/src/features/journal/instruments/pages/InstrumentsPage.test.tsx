import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { Instrument } from '../types';
import { InstrumentsPage } from './InstrumentsPage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const gold: Instrument = {
  id: 'i1',
  symbol: 'XAUUSD',
  contractSize: '100',
  tickSize: '0.01',
  tickValue: '1',
  digits: 2,
  quoteCurrency: 'USD',
  version: 0,
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <InstrumentsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  useAuthStore.setState({ user: member });
  vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { items: [gold], page: 0, size: 50, total: 1 } });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('InstrumentsPage', () => {
  it('lists the instruments with the note on broker values when the member opens it', async () => {
    renderPage();

    expect(await screen.findByText('XAUUSD')).toBeInTheDocument();
    expect(screen.getByText("Match these values to your broker's contract specification.")).toBeInTheDocument();
    expect(document.title).toBe('Instruments · EdgeFromZero');
    expect(apiClient.get).toHaveBeenCalledWith('/api/v1/journal/instruments', { params: { page: 0, size: 50 } });
  });

  it('sends the changed tick value with the loaded version when the member edits an instrument', async () => {
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { ...gold, tickValue: '0.92', version: 1 } });
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Edit XAUUSD' }));
    const dialog = await screen.findByRole('dialog');
    const tickValue = within(dialog).getByLabelText('Tick value');
    await user.clear(tickValue);
    await user.type(tickValue, '0.92');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/journal/instruments/i1', {
        symbol: 'XAUUSD',
        contractSize: '100',
        tickSize: '0.01',
        tickValue: '0.92',
        digits: 2,
        quoteCurrency: 'USD',
        version: 0,
      }),
    );
  });

  it('shows the field error and sends nothing when the new instrument has no symbol', async () => {
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'New instrument' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));

    expect(
      await within(dialog).findByText('Use 1 to 20 letters, digits, dots, underscores or dashes.'),
    ).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('shows the server refusal when the member deletes an instrument that trades use', async () => {
    vi.spyOn(apiClient, 'delete').mockRejectedValue(
      new ApiError(409, 'INSTRUMENT_IN_USE', errorMessage('INSTRUMENT_IN_USE')),
    );
    const user = userEvent.setup();
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Delete XAUUSD' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(errorMessage('INSTRUMENT_IN_USE'));
  });
});
