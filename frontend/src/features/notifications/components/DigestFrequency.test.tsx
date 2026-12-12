import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { DigestFrequency } from './DigestFrequency';

function renderSetting() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <DigestFrequency />
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('DigestFrequency', () => {
  it('shows the loaded frequency selected when the settings load', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { frequency: 'WEEKLY' } });

    renderSetting();

    expect(await screen.findByRole('radiogroup', { name: 'Digest' })).toBeInTheDocument();
    const weekly = screen.getByRole('radio', { name: 'Weekly' });
    await waitFor(() => expect(weekly).toBeChecked());
    expect(screen.getByRole('radio', { name: 'Daily' })).not.toBeChecked();
    expect(get).toHaveBeenCalledWith('/api/v1/me/digest-settings');
  });

  it('saves the new frequency and confirms it when another option is chosen', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { frequency: 'WEEKLY' } });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { frequency: 'DAILY' } });
    renderSetting();
    const daily = await screen.findByRole('radio', { name: 'Daily' });
    await waitFor(() => expect(daily).not.toBeDisabled());

    fireEvent.click(daily);

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/v1/me/digest-settings', { frequency: 'DAILY' }));
    expect(await screen.findByText('Saved: you get the digest every day.')).toBeInTheDocument();
    await waitFor(() => expect(daily).toBeChecked());
  });

  it('shows the message of the error code when saving fails', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { frequency: 'WEEKLY' } });
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(400, 'VALIDATION_FAILED', 'x'));
    renderSetting();
    const daily = await screen.findByRole('radio', { name: 'Daily' });
    await waitFor(() => expect(daily).not.toBeDisabled());

    fireEvent.click(daily);

    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.queryByText('Saved: you get the digest every day.')).not.toBeInTheDocument();
  });

  it('says the setting could not be loaded when the request fails', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', 'x'));

    renderSetting();

    expect(await screen.findByText('Your digest setting could not be loaded.')).toBeInTheDocument();
  });
});
