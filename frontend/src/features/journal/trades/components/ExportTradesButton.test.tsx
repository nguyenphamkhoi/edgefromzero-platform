import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import type { TradeFilter } from '../types';
import { ExportTradesButton } from './ExportTradesButton';

const filter: TradeFilter = { accountId: 'a1', status: 'CLOSED', from: '2026-11-30T23:00:00.000Z' };

function renderButton() {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <ExportTradesButton filter={filter} />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  URL.createObjectURL = vi.fn(() => 'blob:csv');
  URL.revokeObjectURL = vi.fn();
});

afterEach(() => vi.restoreAllMocks());

describe('ExportTradesButton', () => {
  it('loads the export of the current filter and saves it under the server file name when clicked', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: new ArrayBuffer(3),
      headers: { 'content-disposition': 'attachment; filename="journal-trades-2026-12-12.csv"' },
    });
    let saved = '';
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      saved = this.download;
    });
    renderButton();

    await userEvent.click(screen.getByRole('button', { name: 'Export CSV' }));

    await waitFor(() => expect(saved).toBe('journal-trades-2026-12-12.csv'));
    expect(get).toHaveBeenCalledWith(
      '/api/v1/journal/trades/export',
      expect.objectContaining({ params: filter, responseType: 'arraybuffer' }),
    );
    expect(URL.createObjectURL).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('shows the hint to narrow the filter when the answer is EXPORT_TOO_LARGE', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(
      new ApiError(400, 'EXPORT_TOO_LARGE', errorMessage('EXPORT_TOO_LARGE')),
    );
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    renderButton();

    await userEvent.click(screen.getByRole('button', { name: 'Export CSV' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Narrow the filter');
    expect(click).not.toHaveBeenCalled();
  });
});
