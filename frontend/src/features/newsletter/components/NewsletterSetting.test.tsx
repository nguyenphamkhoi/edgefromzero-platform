import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen } from '@testing-library/react';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { NewsletterSetting } from './NewsletterSetting';

function renderSetting() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <NewsletterSetting />
    </QueryClientProvider>,
  );
}

const LABEL = 'Send me the newsletter at my verified email address';

afterEach(() => vi.restoreAllMocks());

describe('NewsletterSetting', () => {
  it('shows the checkbox ticked when the member is subscribed', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { subscribed: true } });
    renderSetting();

    const box = await screen.findByRole('checkbox', { name: LABEL });
    await vi.waitFor(() => expect(box).toBeChecked());
  });

  it('saves in one click and confirms when the member ticks the box', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { subscribed: false } });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { subscribed: true } });
    renderSetting();

    const box = await screen.findByRole('checkbox', { name: LABEL });
    await vi.waitFor(() => expect(box).toBeEnabled());
    fireEvent.click(box);

    expect(await screen.findByText('Saved: you get the newsletter.')).toBeInTheDocument();
    expect(put).toHaveBeenCalledWith('/api/v1/me/newsletter', { subscribed: true });
  });

  it('explains the refusal when the member has no verified address', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { subscribed: false } });
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(409, 'NEWSLETTER_EMAIL_UNVERIFIED', 'x'));
    renderSetting();

    const box = await screen.findByRole('checkbox', { name: LABEL });
    await vi.waitFor(() => expect(box).toBeEnabled());
    fireEvent.click(box);

    expect(await screen.findByRole('alert')).toHaveTextContent('Verify your email address');
  });
});
