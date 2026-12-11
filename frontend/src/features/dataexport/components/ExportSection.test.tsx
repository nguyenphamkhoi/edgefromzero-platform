import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import type { DataExportRow } from '../types';
import { ExportSection } from './ExportSection';

function renderSection() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <ExportSection />
    </QueryClientProvider>,
  );
}

const future = new Date(Date.now() + 3_600_000).toISOString();
const past = new Date(Date.now() - 3_600_000).toISOString();

function row(id: string, status: DataExportRow['status'], expiresAt?: string): DataExportRow {
  return { id, status, requestedAt: '2026-12-10T10:00:00Z', readyAt: undefined, expiresAt };
}

afterEach(() => vi.restoreAllMocks());

describe('ExportSection', () => {
  it('shows the empty state when the member has no requests', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });
    renderSection();

    expect(await screen.findByText('No requests yet.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Request an export' })).toBeEnabled();
  });

  it('lists each request with its status and treats a ready export past its time as expired', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({
      data: [row('a', 'READY', future), row('b', 'READY', past), row('c', 'FAILED'), row('d', 'EXPIRED', past)],
    });
    renderSection();

    const items = await screen.findAllByRole('listitem');
    expect(items).toHaveLength(4);
    expect(items[0]).toHaveTextContent(/Ready: the link was emailed to you and works until/);
    expect(items[1]).toHaveTextContent('Expired or already downloaded');
    expect(items[2]).toHaveTextContent('Failed: you can ask again');
    expect(items[3]).toHaveTextContent('Expired or already downloaded');
  });

  it('disables the button while an export is being prepared', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [row('a', 'REQUESTED')] });
    renderSection();

    expect(await screen.findByText(/Being prepared/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Request an export' })).toBeDisabled();
  });

  it('posts the request and confirms when the member asks for an export', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { id: 'x', status: 'REQUESTED' } });
    renderSection();

    await userEvent.click(await screen.findByRole('button', { name: 'Request an export' }));

    expect(await screen.findByText(/We are preparing your export/)).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/me/exports');
  });

  it('shows the server message when a second request comes within 24 hours', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: [] });
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'EXPORT_TOO_SOON', 'You can request one data export every 24 hours. Please try again later.'),
    );
    renderSection();

    await userEvent.click(await screen.findByRole('button', { name: 'Request an export' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('one data export every 24 hours');
  });
});
