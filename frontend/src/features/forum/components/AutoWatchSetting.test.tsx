import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { AutoWatchSetting } from './AutoWatchSetting';

function renderSetting() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <AutoWatchSetting />
    </QueryClientProvider>,
  );
}

afterEach(() => vi.restoreAllMocks());

describe('AutoWatchSetting', () => {
  it('shows the checkbox ticked when Auto-watch is on', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { autoWatch: true } });

    renderSetting();

    const box = await screen.findByRole('checkbox', { name: 'Watch the threads I start or reply to' });
    await waitFor(() => expect(box).toBeChecked());
    expect(get).toHaveBeenCalledWith('/api/v1/me/forum-settings');
  });

  it('saves the new value and confirms it when the box is unticked', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { autoWatch: true } });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { autoWatch: false } });
    renderSetting();
    const box = await screen.findByRole('checkbox', { name: 'Watch the threads I start or reply to' });
    await waitFor(() => expect(box).toBeChecked());

    fireEvent.click(box);

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/v1/me/forum-settings', { autoWatch: false }));
    expect(
      await screen.findByText('Saved: threads you start or reply to are no longer watched for you.'),
    ).toBeInTheDocument();
    expect(box).not.toBeChecked();
  });

  it('shows the message of the error code when saving fails', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { autoWatch: false } });
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(400, 'VALIDATION_FAILED', 'x'));
    renderSetting();
    const box = await screen.findByRole('checkbox', { name: 'Watch the threads I start or reply to' });
    await waitFor(() => expect(box).not.toBeDisabled());

    fireEvent.click(box);

    expect(await screen.findByRole('alert')).toBeInTheDocument();
  });

  it('says the setting could not be loaded when the request fails', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', 'x'));

    renderSetting();

    expect(await screen.findByText('Your forum setting could not be loaded.')).toBeInTheDocument();
  });
});
