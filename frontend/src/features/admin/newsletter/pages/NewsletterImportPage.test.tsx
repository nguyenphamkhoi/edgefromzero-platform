import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { KitImportResult } from '../types';
import { NewsletterImportPage } from './NewsletterImportPage';

const admin = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['ADMIN'], perms: ['NEWSLETTER_SEND'], mfa: true };
const URL = '/api/v1/admin/newsletter/subscribers/import';

const result = (over: Partial<KitImportResult> = {}): KitImportResult => ({
  dryRun: true,
  rows: 9,
  confirmedCreated: 3,
  unsubscribedCreated: 2,
  pendingUpgraded: 1,
  existingUnchanged: 0,
  skippedUnconfirmed: 1,
  duplicatesMerged: 1,
  refusedCount: 1,
  refused: [{ line: 7, reason: 'The email address is not valid.' }],
  ...over,
});

const csv = () => new File(['email,status\na@example.test,active\n'], 'kit.csv', { type: 'text/csv' });

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <NewsletterImportPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function countOf(label: string) {
  const cell = screen.getByText(label).closest('tr')!;
  return within(cell).getAllByRole('cell').at(-1)?.textContent;
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('NewsletterImportPage', () => {
  it('keeps Import disabled when no dry run of the file has run', async () => {
    const user = userEvent.setup();
    renderPage();

    expect(screen.getByRole('button', { name: 'Import' })).toBeDisabled();
    await user.upload(screen.getByLabelText('Kit export (CSV)'), csv());
    expect(screen.getByRole('button', { name: 'Import' })).toBeDisabled();
  });

  it('shows the counts and the refused rows when the dry run answers', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: result() });
    const user = userEvent.setup();
    renderPage();

    await user.upload(screen.getByLabelText('Kit export (CSV)'), csv());
    await user.click(screen.getByRole('checkbox', { name: 'Assume every row is confirmed' }));
    await user.click(screen.getByRole('button', { name: 'Dry run' }));

    expect(await screen.findByText('Dry run: nothing was stored')).toBeInTheDocument();
    expect(countOf('Rows in the file')).toBe('9');
    expect(countOf('Confirmed subscribers that would be added')).toBe('3');
    expect(countOf('Unsubscribed addresses that would be kept (never mailed)')).toBe('2');
    expect(countOf('Pending subscribers that take the Kit status')).toBe('1');
    expect(countOf('Duplicate rows merged')).toBe('1');
    expect(screen.getByText('The email address is not valid.')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith(URL, expect.any(FormData), { params: { dryRun: true, assumeConfirmed: true } });
    expect(screen.getByRole('button', { name: 'Import' })).toBeEnabled();
  });

  it('imports the same file and shows the final counts when Import follows the dry run', async () => {
    const post = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValueOnce({ data: result() })
      .mockResolvedValueOnce({ data: result({ dryRun: false }) });
    const user = userEvent.setup();
    renderPage();
    await user.upload(screen.getByLabelText('Kit export (CSV)'), csv());
    await user.click(screen.getByRole('button', { name: 'Dry run' }));
    await screen.findByText('Dry run: nothing was stored');

    await user.click(screen.getByRole('button', { name: 'Import' }));

    expect(
      await screen.findByText('Imported: 3 confirmed and 2 unsubscribed added, 1 pending updated.'),
    ).toBeInTheDocument();
    expect(countOf('Confirmed subscribers that were added')).toBe('3');
    expect(post).toHaveBeenLastCalledWith(URL, expect.any(FormData), {
      params: { dryRun: false, assumeConfirmed: false },
    });
    expect(screen.getByRole('button', { name: 'Import' })).toBeDisabled();
  });

  it('asks for a file and sends nothing when none is chosen', async () => {
    const post = vi.spyOn(apiClient, 'post');
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getByRole('button', { name: 'Dry run' }));

    expect(await screen.findByText('Choose the Kit export (CSV).')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('shows the message and the detail when the file has no email column', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(
        400,
        'NEWSLETTER_IMPORT_INVALID',
        'This file is not a Kit subscriber export we can read.',
        [],
        undefined,
        'The file has no email column (email or email_address) in its first line.',
      ),
    );
    const user = userEvent.setup();
    renderPage();
    await user.upload(screen.getByLabelText('Kit export (CSV)'), csv());
    await user.click(screen.getByRole('button', { name: 'Dry run' }));

    const alert = await screen.findByRole('alert');
    expect(within(alert).getByText('This file is not a Kit subscriber export we can read.')).toBeInTheDocument();
    expect(within(alert).getByText(/no email column/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Import' })).toBeDisabled();
  });

  it('shows the message when the export has too many rows', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(
        400,
        'NEWSLETTER_IMPORT_TOO_LARGE',
        'The export has more than 50 000 rows. Split it and import it in parts.',
      ),
    );
    const user = userEvent.setup();
    renderPage();
    await user.upload(screen.getByLabelText('Kit export (CSV)'), csv());
    await user.click(screen.getByRole('button', { name: 'Dry run' }));

    await waitFor(() =>
      expect(screen.getByRole('alert')).toHaveTextContent(
        'The export has more than 50 000 rows. Split it and import it in parts.',
      ),
    );
  });
});
