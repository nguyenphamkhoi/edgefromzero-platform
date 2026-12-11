import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import { testSettings } from '../testSettings';
import { SettingsPage } from './SettingsPage';

const admin = {
  id: 'u1',
  handle: 'ada',
  displayName: 'Ada',
  roles: ['ADMIN'],
  perms: ['SITE_SETTINGS'],
  mfa: true,
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <SettingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  useAuthStore.setState({ user: admin });
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('SettingsPage', () => {
  it('shows the Site tab with the effective values when an Administrator opens it', async () => {
    const get = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValue({ data: { settings: testSettings({ 'site.banner': 'Maintenance tonight' }) } });

    renderPage();

    expect(await screen.findByLabelText('Site name')).toHaveValue('EdgeFromZero');
    expect(screen.getByLabelText('Announcement banner')).toHaveValue('Maintenance tonight');
    expect(screen.getByRole('button', { name: 'Reset Announcement banner to default' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Reset Site name to default' })).toBeNull();
    for (const tab of ['Site', 'Registration', 'Trust levels', 'Forum limits', 'Quotas']) {
      expect(screen.getByRole('tab', { name: tab })).toBeInTheDocument();
    }
    expect(document.title).toBe('Settings · EdgeFromZero');
    expect(get).toHaveBeenCalledWith('/api/v1/admin/settings');
  });

  it('shows a warning and reads nothing when the member lacks SITE_SETTINGS', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['USER_MANAGE'] } });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not change the site settings.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });

  it('sends only the changed keys and shows that they are saved when the save succeeds', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { settings: testSettings() } });
    const put = vi
      .spyOn(apiClient, 'put')
      .mockResolvedValue({ data: { settings: testSettings({ 'site.name': 'Edge', 'registration.open': false }) } });
    const user = userEvent.setup();
    renderPage();

    const name = await screen.findByLabelText('Site name');
    await user.clear(name);
    await user.type(name, 'Edge');
    await user.click(screen.getByRole('tab', { name: 'Registration' }));
    await user.click(await screen.findByLabelText('Registration open'));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('The settings are saved.')).toBeInTheDocument();
    expect(put).toHaveBeenCalledWith('/api/v1/admin/settings', {
      values: { 'site.name': 'Edge', 'registration.open': false },
    });
  });

  it('sends nothing and says so when no value changed', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { settings: testSettings() } });
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderPage();

    await screen.findByLabelText('Site name');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('Nothing has changed.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('sends "" for an emptied forum limit when the Administrator removes the limit', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { settings: testSettings() } });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { settings: testSettings() } });
    const user = userEvent.setup();
    renderPage();

    await screen.findByLabelText('Site name');
    await user.click(screen.getByRole('tab', { name: 'Forum limits' }));
    await user.clear(await screen.findByLabelText('Level 2: threads per day'));
    await user.clear(screen.getByLabelText('Level 3: threads per day'));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/admin/settings', {
        values: { 'forum.limits.level2.threadsPerDay': '' },
      }),
    );
  });

  it('opens the tab of the first invalid field and sends nothing when a cross-key rule fails', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { settings: testSettings() } });
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderPage();

    await screen.findByLabelText('Site name');
    await user.click(screen.getByRole('tab', { name: 'Trust levels' }));
    const replies = await screen.findByLabelText('Level 2: replies written');
    await user.clear(replies);
    await user.type(replies, '3');
    await user.click(screen.getByRole('tab', { name: 'Site' }));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('Must not be below level 1 (5).')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Trust levels' })).toHaveAttribute('aria-selected', 'true');
    expect(put).not.toHaveBeenCalled();
  });

  it('shows the field error of the server on the named field and opens its tab when the answer is SETTING_INVALID', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { settings: testSettings() } });
    vi.spyOn(apiClient, 'put').mockRejectedValue(
      new ApiError(400, 'SETTING_INVALID', errorMessage('SETTING_INVALID'), [
        { field: 'quota.forumImageMb', message: 'quota.forumImageMb must be a whole number from 1 to 10000.' },
      ]),
    );
    const user = userEvent.setup();
    renderPage();

    await screen.findByLabelText('Site name');
    await user.click(screen.getByRole('tab', { name: 'Quotas' }));
    const quota = await screen.findByLabelText('Forum images per member (MB)');
    await user.clear(quota);
    await user.type(quota, '60');
    await user.click(screen.getByRole('tab', { name: 'Site' }));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('Must be a whole number from 1 to 10000.')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Quotas' })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByRole('alert')).toHaveTextContent(errorMessage('SETTING_INVALID'));
  });

  it('sends null for the key and shows the default when the Administrator resets a field', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: { settings: testSettings({ 'site.banner': 'Maintenance tonight' }) },
    });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { settings: testSettings() } });
    const user = userEvent.setup();
    renderPage();

    await screen.findByLabelText('Site name');
    await user.click(screen.getByRole('button', { name: 'Reset Announcement banner to default' }));

    await waitFor(() => expect(screen.getByLabelText('Announcement banner')).toHaveValue(''));
    expect(put).toHaveBeenCalledWith('/api/v1/admin/settings', { values: { 'site.banner': null } });
    expect(screen.queryByRole('button', { name: 'Reset Announcement banner to default' })).toBeNull();
  });

  it('adds a social link and sends the list when the Administrator saves it', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { settings: testSettings() } });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { settings: testSettings() } });
    const user = userEvent.setup();
    renderPage();

    await screen.findByLabelText('Site name');
    await user.click(screen.getByRole('button', { name: 'Add link' }));
    await user.type(screen.getByLabelText('Link 1 name'), 'YouTube');
    await user.type(screen.getByLabelText('Link 1 address'), 'http://example.com');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('Enter an https address, such as https://example.com/channel.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();

    await user.clear(screen.getByLabelText('Link 1 address'));
    await user.type(screen.getByLabelText('Link 1 address'), 'https://example.com/channel');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/admin/settings', {
        values: { 'site.socialLinks': [{ name: 'YouTube', url: 'https://example.com/channel' }] },
      }),
    );
  });
});
