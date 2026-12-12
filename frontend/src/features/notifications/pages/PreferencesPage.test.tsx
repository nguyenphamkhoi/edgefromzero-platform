import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import type { NotificationPreference } from '../types';
import { PreferencesPage } from './PreferencesPage';

const ALL = ['IN_APP', 'EMAIL', 'DIGEST', 'OFF'] as const;

const rows: NotificationPreference[] = [
  { type: 'REPLY_IN_WATCHED', channel: 'DIGEST', defaultChannel: 'DIGEST', allowedChannels: [...ALL] },
  { type: 'MENTION', channel: 'EMAIL', defaultChannel: 'EMAIL', allowedChannels: [...ALL] },
  { type: 'NEW_POST', channel: 'DIGEST', defaultChannel: 'DIGEST', allowedChannels: ['DIGEST', 'OFF'] },
];

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/account/preferences']}>
        <PreferencesPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

async function choose(typeLabel: string, optionLabel: string) {
  fireEvent.mouseDown(await screen.findByRole('combobox', { name: typeLabel }));
  const options = await screen.findAllByTitle(optionLabel);
  const option = options.at(-1);
  if (!option) throw new Error(`No option ${optionLabel}`);
  fireEvent.click(option);
}

afterEach(() => vi.restoreAllMocks());

describe('PreferencesPage', () => {
  it('shows one labelled select per type with its current channel when the list loads', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: rows });
    renderPage();

    expect(await screen.findByRole('combobox', { name: 'Replies in threads I watch' })).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Mentions of me' })).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'New blog posts' })).toBeInTheDocument();
    expect(screen.getByText('In the app and by email (default)')).toBeInTheDocument();
    expect(document.title).toContain('Notification preferences');
  });

  it('offers only the allowed channels when a type has fewer', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: rows });
    renderPage();

    fireEvent.mouseDown(await screen.findByRole('combobox', { name: 'New blog posts' }));
    const list = await screen.findByRole('listbox');
    expect(within(list).getAllByRole('option')).toHaveLength(2);
  });

  it('saves on change and shows a confirmation line when the answer is the row', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: rows });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({
      data: { ...rows[1], channel: 'OFF' },
    });
    renderPage();

    await choose('Mentions of me', 'Off');

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/me/notification-preferences/MENTION', { channel: 'OFF' }),
    );
    expect(await screen.findByText('Saved: Mentions of me: Off.')).toBeInTheDocument();
  });

  it('shows the message of the error code when saving fails', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: rows });
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(400, 'CHANNEL_NOT_ALLOWED', 'x'));
    renderPage();

    await choose('Replies in threads I watch', 'Off');

    expect(await screen.findByRole('alert')).toHaveTextContent('This notification type does not offer that channel.');
  });

  it('says the list could not be loaded when the request fails', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', 'x'));
    renderPage();

    expect(await screen.findByText('Your preferences could not be loaded.')).toBeInTheDocument();
  });
});
