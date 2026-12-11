import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import { NewTradePage } from './NewTradePage';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <NewTradePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  useAuthStore.setState({ user: member });
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
    Promise.resolve(
      url === '/api/v1/me'
        ? { data: { timeZone: 'Europe/Berlin' } }
        : { data: { items: [], page: 0, size: 100, total: 0 } },
    ),
  );
});

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('NewTradePage', () => {
  it('shows the opening fields and the exits editor when the stage is open', async () => {
    renderPage();

    expect(await screen.findByLabelText('Entry price')).toBeInTheDocument();
    expect(screen.getByLabelText('Opened at')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add partial exit' })).toBeInTheDocument();
    expect(screen.getByText('Plan (optional)')).toBeInTheDocument();
    expect(document.title).toBe('New trade · EdgeFromZero');
  });

  it('shows only the plan when the stage is planned', async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByLabelText('Entry price');

    await user.click(screen.getByText('Planned'));

    expect(screen.getByLabelText('Planned entry')).toBeInTheDocument();
    expect(screen.getByLabelText('Planned stop loss')).toBeInTheDocument();
    expect(screen.queryByLabelText('Entry price')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add partial exit' })).not.toBeInTheDocument();
  });

  it('adds a partial exit for the open size when the stage is closed', async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByLabelText('Entry price');

    await user.click(screen.getByText('Closed'));
    await user.type(screen.getByLabelText('Size'), '2');
    await user.click(screen.getByRole('button', { name: 'Add partial exit' }));

    expect(screen.getByLabelText('Exit 1 size')).toHaveValue('2');
    expect(screen.getByText('Exited 2 of 2.')).toBeInTheDocument();
  });

  it('refuses exits when they add up to more than the size', async () => {
    const user = userEvent.setup();
    const post = vi.spyOn(apiClient, 'post');
    renderPage();
    await screen.findByLabelText('Entry price');

    await user.type(screen.getByLabelText('Size'), '1');
    await user.click(screen.getByRole('button', { name: 'Add partial exit' }));
    await user.click(screen.getByRole('button', { name: 'Add partial exit' }));
    await user.type(screen.getByLabelText('Exit 2 size'), '0.5');
    await user.click(screen.getByRole('button', { name: 'Save trade' }));

    expect(await screen.findByText("The exits add up to 1.5, more than the trade's size of 1.")).toBeInTheDocument();
    expect(screen.getByText('Exited 1.5 of 1.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });
  it('shows the pre-trade checklist in the plan of an open trade', async () => {
    vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
      Promise.resolve(
        url === '/api/v1/me'
          ? { data: { timeZone: 'Europe/Berlin' } }
          : url === '/api/v1/journal/checklist'
            ? { data: { items: [{ itemKey: 'avoid:m1', text: 'Avoid: Moved the stop', source: 'AVOID_MISTAKE' }] } }
            : { data: { items: [], page: 0, size: 100, total: 0 } },
      ),
    );
    renderPage();

    expect(await screen.findByText('Pre-trade checklist')).toBeInTheDocument();
    expect(await screen.findByRole('radiogroup', { name: 'Avoid: Moved the stop' })).toBeInTheDocument();
  });
});
