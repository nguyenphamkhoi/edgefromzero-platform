import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { SubscribeForm } from './SubscribeForm';

function renderForm() {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <SubscribeForm />
    </QueryClientProvider>,
  );
}

function submit(email: string) {
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: email } });
  fireEvent.click(screen.getByRole('button', { name: 'Subscribe' }));
}

afterEach(() => vi.restoreAllMocks());

describe('SubscribeForm', () => {
  it('posts the trimmed lower-cased address and shows the same answer when the server accepts it', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: {} });
    renderForm();

    submit('  Ada@Example.TEST ');

    expect(await screen.findByText('Check your inbox to confirm')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/public/newsletter/subscriptions', { email: 'ada@example.test' });
  });

  it('shows the field message and posts nothing when the address is not valid', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderForm();

    submit('not-an-address');

    expect(await screen.findByText('Enter a valid email address.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('names the wait when the server answers 429', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(429, 'RATE_LIMITED', 'x', [], 1800));
    renderForm();

    submit('ada@example.test');

    expect(await screen.findByRole('alert')).toHaveTextContent('Please wait 30 minutes');
  });

  it('shows the captcha message when the bot check fails', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(400, 'CAPTCHA_FAILED', 'x'));
    renderForm();

    submit('ada@example.test');

    expect(await screen.findByRole('alert')).toHaveTextContent('not a robot');
  });

  it('keeps the honeypot away from screen readers and the keyboard when the form renders', () => {
    renderForm();

    const trap = screen.getByTestId('newsletter-honeypot');
    expect(trap).toHaveAttribute('aria-hidden', 'true');
    const input = trap.querySelector('input');
    expect(input).toHaveAttribute('tabindex', '-1');
    expect(input).toHaveAttribute('autocomplete', 'off');
    expect(screen.queryByRole('textbox', { name: /website/i })).not.toBeInTheDocument();
  });

  it('sends the honeypot as it is when a bot fills it', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: {} });
    renderForm();

    const trap = screen.getByTestId('newsletter-honeypot').querySelector('input');
    if (!trap) throw new Error('no honeypot');
    fireEvent.change(trap, { target: { value: 'https://spam.example' } });
    submit('bot@example.test');

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/public/newsletter/subscriptions', {
        email: 'bot@example.test',
        website: 'https://spam.example',
      }),
    );
  });
});
