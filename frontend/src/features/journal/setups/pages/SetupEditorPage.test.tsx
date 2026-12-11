import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { Setup } from '../types';
import { SetupEditorPage } from './SetupEditorPage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const breakout: Setup = {
  id: 's1',
  name: 'Breakout',
  description: null,
  timeframes: ['M15', 'H4'],
  rules: ['Trend on H4', 'Break of the range', 'Retest holds'],
  confluences: ['London open'],
  active: true,
  version: 4,
};

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/journal/setups" element={<p>Setups list</p>} />
          <Route path="/journal/setups/:id" element={<SetupEditorPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: member }));

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('SetupEditorPage', () => {
  it('creates the setup with the rules in the order added and the timeframes shortest first when the form is valid', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: breakout });
    const user = userEvent.setup();
    renderAt('/journal/setups/new');

    await user.type(screen.getByLabelText('Name'), 'Breakout');
    await user.click(screen.getByRole('checkbox', { name: 'H4' }));
    await user.click(screen.getByRole('checkbox', { name: 'M15' }));
    await user.type(screen.getByLabelText('New rule'), 'Trend on H4{Enter}');
    await user.type(screen.getByLabelText('New rule'), 'Retest holds{Enter}');
    await user.type(screen.getByLabelText('New confluence'), 'London open');
    await user.click(screen.getByRole('button', { name: 'Add confluence' }));
    await user.click(screen.getByRole('button', { name: 'Create' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/journal/setups', {
        name: 'Breakout',
        description: null,
        timeframes: ['M15', 'H4'],
        rules: ['Trend on H4', 'Retest holds'],
        confluences: ['London open'],
      }),
    );
    expect(await screen.findByText('Setups list')).toBeInTheDocument();
    expect(document.title).toBe('New setup · EdgeFromZero');
  });

  it('shows the field errors and sends nothing when the setup has no name or timeframe', async () => {
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderAt('/journal/setups/new');

    await user.click(screen.getByRole('button', { name: 'Create' }));

    expect(await screen.findByText('Enter a name.')).toBeInTheDocument();
    expect(screen.getByText('Choose at least one timeframe.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('shows the server refusal when the name is already taken', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'SETUP_NAME_TAKEN', errorMessage('SETUP_NAME_TAKEN')),
    );
    const user = userEvent.setup();
    renderAt('/journal/setups/new');

    await user.type(screen.getByLabelText('Name'), 'Breakout');
    await user.click(screen.getByRole('checkbox', { name: 'H1' }));
    await user.click(screen.getByRole('button', { name: 'Create' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'You already have a setup with this name. Choose another name.',
    );
    expect(screen.queryByText('Setups list')).toBeNull();
  });

  it('sends the reordered rules with the loaded version and active flag when the member moves a rule by keyboard and button', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: breakout });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: { ...breakout, version: 5 } });
    const user = userEvent.setup();
    renderAt('/journal/setups/s1');

    const rules = await screen.findByRole('list', { name: 'Rules' });
    await user.click(within(rules).getByLabelText('Rule 3'));
    await user.keyboard('{Alt>}{ArrowUp}{/Alt}');
    expect(within(rules).getByLabelText('Rule 2')).toHaveFocus();
    expect(within(rules).getByLabelText('Rule 2')).toHaveValue('Retest holds');
    await user.click(within(rules).getByRole('button', { name: 'Move rule 1 down' }));
    expect(within(rules).getByRole('button', { name: 'Move rule 2 down' })).toHaveFocus();
    await user.click(within(rules).getByRole('button', { name: 'Remove rule 3' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/journal/setups/s1', {
        name: 'Breakout',
        description: null,
        timeframes: ['M15', 'H4'],
        rules: ['Retest holds', 'Trend on H4'],
        confluences: ['London open'],
        active: true,
        version: 4,
      }),
    );
  });

  it('shows the not-found message when the setup does not exist or is another member’s', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'SETUP_NOT_FOUND', errorMessage('SETUP_NOT_FOUND')));
    renderAt('/journal/setups/other');

    expect(await screen.findByRole('alert')).toHaveTextContent('That setup does not exist or was deleted.');
    expect(screen.queryByRole('button', { name: 'Save' })).toBeNull();
  });
});
